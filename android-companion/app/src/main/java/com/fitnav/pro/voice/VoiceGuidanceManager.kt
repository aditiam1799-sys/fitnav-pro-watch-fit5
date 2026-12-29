package com.fitnav.pro.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import com.fitnav.pro.model.ManeuverCode
import java.util.Locale

/**
 * Panduan suara navigasi Bahasa Indonesia (TextToSpeech Android):
 * - Belokan 300 m, 100 m, sekarang
 * - Peringatan kamera ETLE / Speed Camera di depan
 * - Peringatan batas kecepatan terlampaui (Overspeed)
 * - Auto Re-Route saat keluar jalur
 * Dapat di-mute langsung dari layar Huawei Watch Fit 5 Pro.
 */
class VoiceGuidanceManager(context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var isReady = false

    @Volatile
    var isEnabled: Boolean = true

    private var lastSpokenKey: String = ""
    private var lastOverspeedSpokenMs: Long = 0L
    private var lastCameraSpokenMs: Long = 0L

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale("id", "ID"))
            isReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(1.05f)
        }
    }

    fun announceTurnIfNeeded(stepIdx: Int, maneuver: ManeuverCode, distMeters: Int, streetName: String) {
        if (!isEnabled || !isReady) return
        val bucket = when {
            distMeters <= 30 -> "now"
            distMeters in 75..125 -> "100m"
            distMeters in 270..330 -> "300m"
            else -> return
        }
        val key = "$stepIdx:$bucket:${maneuver.code}"
        if (key == lastSpokenKey) return
        lastSpokenKey = key

        val phrase = when {
            maneuver == ManeuverCode.ARRIVE -> maneuver.spokenId
            bucket == "now" -> "Sekarang, ${maneuver.spokenId} ke $streetName"
            bucket == "100m" -> "Dalam seratus meter, ${maneuver.spokenId} ke $streetName"
            else -> "Dalam tiga ratus meter, ${maneuver.spokenId} ke $streetName"
        }
        speak(phrase)
    }

    fun announceSpeedCamera(distMeters: Int, limitKmh: Int) {
        if (!isEnabled || !isReady) return
        val now = System.currentTimeMillis()
        if (now - lastCameraSpokenMs < 25_000L) return
        lastCameraSpokenMs = now
        val rounded = ((distMeters / 50) * 50).coerceAtLeast(50)
        speak("Perhatian, kamera ETLE $rounded meter di depan. Batas kecepatan $limitKmh kilometer per jam.")
    }

    fun announceOverspeed(limitKmh: Int) {
        if (!isEnabled || !isReady) return
        val now = System.currentTimeMillis()
        if (now - lastOverspeedSpokenMs < 15_000L) return
        lastOverspeedSpokenMs = now
        speak("Peringatan, batas kecepatan $limitKmh kilometer per jam terlampaui.")
    }

    fun announceRerouting() {
        if (!isEnabled || !isReady) return
        speak("Keluar jalur. Menghitung ulang rute.")
    }

    private fun speak(text: String) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "fitnav_${System.currentTimeMillis()}")
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
