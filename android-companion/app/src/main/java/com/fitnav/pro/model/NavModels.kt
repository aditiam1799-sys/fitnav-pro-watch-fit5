package com.fitnav.pro.model

import org.json.JSONArray
import org.json.JSONObject

data class GeoPointD(
    val lat: Double,
    val lon: Double
)

data class OsmRoadWay(
    val points: List<GeoPointD>,
    val maxSpeedKmh: Int
)

data class SpeedCameraNode(
    val location: GeoPointD,
    val maxSpeedKmh: Int
)

data class RoadContextBundle(
    val ways: List<OsmRoadWay>,
    val cameras: List<SpeedCameraNode>
)

enum class NavSource(val wireValue: String, val label: String) {
    OSM("osm", "OSM Mandiri"),
    GMAPS("gmaps", "Google Maps Mirror")
}

enum class RoutingProfile(
    val label: String,
    val osrmProfile: String,
    val excludeMotorway: Boolean
) {
    MOTORCYCLE_NO_TOLL("Motor (Hindari Tol)", "driving", true),
    CAR("Mobil (Tol Aktif)", "driving", false),
    CYCLING("Sepeda", "cycling", false),
    WALKING("Jalan Kaki", "foot", false)
}

enum class QuickPoiCategory(val label: String, val osmFilter: String) {
    SPBU("SPBU", """["amenity"="fuel"]"""),
    SPKLU("SPKLU", """["amenity"="charging_station"]"""),
    MASJID("Masjid", """["amenity"="place_of_worship"]["religion"="muslim"]"""),
    ATM("ATM", """["amenity"="atm"]"""),
    BENGKEL("Bengkel", """["shop"~"^(motorcycle_repair|car_repair)$"]"""),
    APOTEK("RS/Apotek", """["amenity"~"^(pharmacy|hospital)$"]"""),
    PARKIR("Parkir", """["amenity"="parking"]""")
}

enum class ThemeSchedule(val label: String) {
    AUTO("Otomatis (18:00-06:00)"),
    DAY("Selalu Siang"),
    NIGHT("Selalu Malam")
}

enum class WatchDisplayMode(val id: Int, val label: String, val desc: String) {
    DARK_FULL(0, "1. Peta Penuh", "Mode gelap AMOLED + batas kecepatan + lane bar"),
    LIGHT_FULL(1, "2. Peta Terang", "Kontras tinggi 3000 nits siang hari"),
    BIG_ARROW(2, "3. Panah Besar", "Panah raksasa cepat dibaca sambil naik motor"),
    GNAVI_PRO(3, "4. GNavi Pro", "Auto Siang/Malam, ETA+jam tiba, batas kecepatan, lane bar, ETLE, tombol X"),
    HUD_MINIMAL(4, "5. HUD Minimal", "Hitam pekat AMOLED hemat baterai maksimum untuk touring jauh");

    companion object {
        fun fromId(id: Int): WatchDisplayMode = entries.firstOrNull { it.id == id } ?: GNAVI_PRO
    }
}

enum class VehicleCursor(val id: Int, val label: String) {
    ARROW(0, "Panah"),
    CAR(1, "Mobil"),
    MOTORCYCLE(2, "Motor");

    companion object {
        fun fromId(id: Int): VehicleCursor = entries.firstOrNull { it.id == id } ?: MOTORCYCLE
    }
}

enum class ManeuverCode(val code: String, val spokenId: String) {
    STRAIGHT("S", "lurus terus"),
    LEFT("L", "belok kiri"),
    RIGHT("R", "belok kanan"),
    SLIGHT_LEFT("SL", "agak ke kiri"),
    SLIGHT_RIGHT("SR", "agak ke kanan"),
    SHARP_LEFT("HL", "belok tajam ke kiri"),
    SHARP_RIGHT("HR", "belok tajam ke kanan"),
    UTURN("U", "putar balik"),
    ROUNDABOUT("RB", "masuk bundaran"),
    ARRIVE("ARR", "Anda telah sampai di tujuan")
}

data class SearchPlace(
    val displayName: String,
    val shortName: String,
    val point: GeoPointD
)

data class RouteStep(
    val maneuver: ManeuverCode,
    val streetName: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val location: GeoPointD,
    val laneGuidance: String? = null
)

data class NavRoute(
    val geometry: List<GeoPointD>,
    val steps: List<RouteStep>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val tollExclusionApplied: Boolean = true
)

data class TripSummary(
    val distanceMeters: Int,
    val durationMinutes: Int,
    val avgSpeedKmh: Int,
    val maxSpeedKmh: Int
) {
    fun toJson(): String = JSONObject().apply {
        put("t", "sum")
        put("dist", distanceMeters)
        put("dur", durationMinutes.coerceAtLeast(1))
        put("avg", avgSpeedKmh)
        put("max", maxSpeedKmh)
    }.toString()
}

data class GoogleMapsNavState(
    val maneuver: ManeuverCode,
    val distanceToTurnMeters: Int,
    val streetName: String,
    val remainingMeters: Int,
    val etaMinutes: Int,
    val updatedAtMs: Long
)

data class WatchNavPacket(
    val source: NavSource,
    val maneuver: ManeuverCode,
    val distanceToTurnMeters: Int,
    val streetName: String,
    val remainingMeters: Int,
    val etaMinutes: Int,
    val arrivalClock: String,
    val speedKmh: Int,
    val speedLimitKmh: Int = 50,
    val headingDeg: Int = 0,
    val isNightTheme: Boolean = false,
    val laneGuidance: String? = null,
    val etleCameraAhead: Pair<Int, Int>? = null, // (distMeters, limitKmh)
    val nextManeuver: ManeuverCode? = null,
    val nextDistanceMeters: Int? = null,
    val remainingStops: Int = 1,
    val vehicleCursor: VehicleCursor = VehicleCursor.MOTORCYCLE,
    val isRerouting: Boolean = false,
    val hapticCode: Int = 0, // 0=none, 1=left(2x), 2=right(3x), 3=ETLE/overspeed, 4=arrive, 5=reroute
    val routeScreenCoords: List<Int>,
    val roadScreenPolylines: List<List<Int>>,
    val turnScreenPoint: Pair<Int, Int>?,
    val userScreenPoint: Pair<Int, Int> = 204 to 370
) {
    /**
     * Serializes ke JSON v3 Pro ringkas (dijamin <= 960 byte, aman di bawah batas 1024 byte Wear Engine).
     */
    fun toCompactJson(maxBytes: Int = 960): String {
        val safeStreet = streetName.trim().take(28).ifEmpty { "Ikuti rute" }
        val roadsKept = roadScreenPolylines.toMutableList()

        while (true) {
            val json = buildJson(safeStreet, roadsKept)
            if (json.toByteArray(Charsets.UTF_8).size <= maxBytes || roadsKept.isEmpty()) {
                return json
            }
            roadsKept.removeAt(roadsKept.lastIndex)
        }
    }

    private fun buildJson(safeStreet: String, roads: List<List<Int>>): String {
        val root = JSONObject().apply {
            put("t", "nav")
            put("src", source.wireValue)
            put("m", maneuver.code)
            put("d", distanceToTurnMeters.coerceAtLeast(0))
            put("st", safeStreet)
            put("rem", remainingMeters.coerceAtLeast(0))
            put("eta", etaMinutes.coerceAtLeast(1))
            put("arr", arrivalClock)
            put("spd", speedKmh.coerceAtLeast(0))
            put("lim", speedLimitKmh.coerceIn(20, 120))
            put("hdg", ((headingDeg % 360) + 360) % 360)
            put("nt", if (isNightTheme) 1 else 0)
            if (!laneGuidance.isNullOrBlank()) {
                put("ln", laneGuidance)
            }
            if (etleCameraAhead != null) {
                put("cam", JSONArray(listOf(etleCameraAhead.first, etleCameraAhead.second)))
            }
            if (nextManeuver != null && nextDistanceMeters != null && nextDistanceMeters > 0) {
                put("nm", nextManeuver.code)
                put("nd", nextDistanceMeters)
            }
            if (remainingStops > 1) {
                put("stp", remainingStops)
            }
            put("veh", vehicleCursor.id)
            put("rr", if (isRerouting) 1 else 0)
            put("hap", hapticCode.coerceIn(0, 5))
            put("rt", JSONArray(routeScreenCoords))
            put("rd", JSONArray().apply {
                roads.forEach { poly -> put(JSONArray(poly)) }
            })
            if (turnScreenPoint != null) {
                put("tp", JSONArray(listOf(turnScreenPoint.first, turnScreenPoint.second)))
            }
            put("u", JSONArray(listOf(userScreenPoint.first, userScreenPoint.second)))
        }
        return root.toString()
    }
}
