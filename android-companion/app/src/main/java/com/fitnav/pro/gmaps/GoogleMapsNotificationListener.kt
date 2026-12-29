package com.fitnav.pro.gmaps

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.fitnav.pro.model.GoogleMapsNavState
import com.fitnav.pro.model.ManeuverCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Menangkap notifikasi navigasi aktif dari Google Maps (Mode Mirror — seperti G Nav).
 *
 * Mendukung format notifikasi Google Maps Bahasa Indonesia & Inggris:
 * - Contoh Title: "110 m · Jalan Malioboro" / "Belok kanan ke Jl. Sudirman"
 * - Contoh SubText/Text: "1 mnt (290 m) · Tiba 17.50" / "6 min · 1.8 km"
 */
class GoogleMapsNotificationListener : NotificationListenerService() {

    companion object {
        private const val GMAPS_PKG = "com.google.android.apps.maps"

        private val _liveNavState = MutableStateFlow<GoogleMapsNavState?>(null)
        val liveNavState: StateFlow<GoogleMapsNavState?> = _liveNavState.asStateFlow()

        private val DISTANCE_REGEX = Regex(
            pattern = """(\d+(?:[.,]\d+)?)\s*(km|m)\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val ETA_MIN_REGEX = Regex(
            pattern = """(\d+)\s*(mnt|menit|min|mins|hr|jam)\b""",
            option = RegexOption.IGNORE_CASE
        )
        // Strip arrival clock text such as "Tiba 18.20" before checking for ARRIVE maneuvers.
        private val ARRIVAL_CLOCK_REGEX = Regex(
            pattern = """\b(?:tiba|eta|arrives?|arrival)\s*(?:pukul\s*|at\s*)?\d{1,2}[:.]\d{2}\b""",
            option = RegexOption.IGNORE_CASE
        )
        private val ETA_SUMMARY_REGEX = Regex(
            pattern = """^\d+\s*(?:mnt|menit|min|mins|hr|jam)\b""",
            option = RegexOption.IGNORE_CASE
        )

        fun parseNotificationText(
            title: String,
            text: String,
            subText: String,
            nowMs: Long = System.currentTimeMillis()
        ): GoogleMapsNavState? {
            val combined = "$title $text $subText".trim()
            if (combined.isBlank()) return null

            val distToTurn = extractMeters(title) ?: extractMeters(text) ?: 0
            val remainingMeters = extractMeters(subText)
                ?: extractAllMeters(combined).lastOrNull()
                ?: distToTurn

            val etaMin = extractEtaMinutes("$subText $text") ?: 1
            val maneuverSource = ARRIVAL_CLOCK_REGEX.replace("$title $text", " ")
            val maneuver = inferManeuver(maneuverSource)

            val cleanedStreet = cleanStreetName(title, text)

            return GoogleMapsNavState(
                maneuver = maneuver,
                distanceToTurnMeters = distToTurn,
                streetName = cleanedStreet,
                remainingMeters = remainingMeters,
                etaMinutes = etaMin,
                updatedAtMs = nowMs
            )
        }

        private fun extractAllMeters(input: String): List<Int> {
            return DISTANCE_REGEX.findAll(input).mapNotNull { match ->
                val rawNum = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return@mapNotNull null
                val unit = match.groupValues[2].lowercase(Locale.ROOT)
                if (unit == "km") (rawNum * 1000).toInt() else rawNum.toInt()
            }.toList()
        }

        private fun extractMeters(input: String): Int? = extractAllMeters(input).firstOrNull()

        private fun extractEtaMinutes(input: String): Int? {
            var totalMin = 0
            var found = false
            for (match in ETA_MIN_REGEX.findAll(input)) {
                val value = match.groupValues[1].toIntOrNull() ?: continue
                val unit = match.groupValues[2].lowercase(Locale.ROOT)
                totalMin += if (unit == "hr" || unit == "jam") value * 60 else value
                found = true
            }
            return if (found) totalMin.coerceAtLeast(1) else null
        }

        private fun inferManeuver(raw: String): ManeuverCode {
            val s = raw.lowercase(Locale.ROOT)
            return when {
                s.contains("sampai") ||
                    s.contains("tiba di") ||
                    s.contains("telah tiba") ||
                    s.contains("anda tiba") ||
                    s.contains("arrived") ||
                    s.contains("arrive at") ||
                    s.contains("destination") ->
                    ManeuverCode.ARRIVE
                s.contains("bundaran") || s.contains("roundabout") || s.contains("rotary") ->
                    ManeuverCode.ROUNDABOUT
                s.contains("putar balik") || s.contains("u-turn") || s.contains("u turn") ->
                    ManeuverCode.UTURN
                s.contains("tajam kiri") || s.contains("sharp left") ->
                    ManeuverCode.SHARP_LEFT
                s.contains("tajam kanan") || s.contains("sharp right") ->
                    ManeuverCode.SHARP_RIGHT
                s.contains("agak kiri") || s.contains("slight left") || s.contains("keep left") || s.contains("tetap di kiri") ->
                    ManeuverCode.SLIGHT_LEFT
                s.contains("agak kanan") || s.contains("slight right") || s.contains("keep right") || s.contains("tetap di kanan") ->
                    ManeuverCode.SLIGHT_RIGHT
                s.contains("kiri") || s.contains("left") ->
                    ManeuverCode.LEFT
                s.contains("kanan") || s.contains("right") ->
                    ManeuverCode.RIGHT
                else ->
                    ManeuverCode.STRAIGHT
            }
        }

        private fun cleanStreetName(title: String, text: String): String {
            val textLooksLikeEta = text.isBlank() ||
                ARRIVAL_CLOCK_REGEX.containsMatchIn(text) ||
                ETA_SUMMARY_REGEX.containsMatchIn(text.trim()) ||
                text.contains("eta", ignoreCase = true)

            val candidate = when {
                !textLooksLikeEta -> text
                title.contains("·") -> title.substringAfter("·").trim()
                title.contains("-") -> title.substringAfter("-").trim()
                else -> title
            }
            return candidate
                .replace(Regex("""^(belok\s+(kiri|kanan)|turn\s+(left|right))\s+(ke|onto|toward|menuju)\s+""", RegexOption.IGNORE_CASE), "")
                .replace(ARRIVAL_CLOCK_REGEX, "")
                .replace(DISTANCE_REGEX, "")
                .replace("·", "")
                .trim()
                .take(28)
                .ifBlank { "Google Maps" }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName != GMAPS_PKG) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()

        val parsed = parseNotificationText(title, text, subText)
        if (parsed != null) {
            _liveNavState.value = parsed
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.packageName == GMAPS_PKG) {
            _liveNavState.value = null
        }
    }
}
