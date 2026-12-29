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

enum class NavSource(val wireValue: String, val label: String) {
    OSM("osm", "OSM Mandiri"),
    GMAPS("gmaps", "Google Maps Mirror")
}

enum class WatchDisplayMode(val id: Int, val label: String, val desc: String) {
    DARK_FULL(0, "1. Peta Penuh", "Mode gelap AMOLED, hemat baterai"),
    LIGHT_FULL(1, "2. Peta Terang", "Kontras tinggi di bawah matahari"),
    BIG_ARROW(2, "3. Panah Besar", "Cepat dibaca sambil naik motor"),
    GNAVI_PRO(3, "4. GNavi Pro", "ETA+jam tiba atas, batas kecepatan kiri, dock kuning + tombol X bawah");

    companion object {
        fun fromId(id: Int): WatchDisplayMode = entries.firstOrNull { it.id == id } ?: GNAVI_PRO
    }
}

enum class VehicleCursor(val id: Int, val label: String) {
    ARROW(0, "Panah"),
    CAR(1, "Mobil"),
    MOTORCYCLE(2, "Motor");

    companion object {
        fun fromId(id: Int): VehicleCursor = entries.firstOrNull { it.id == id } ?: CAR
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
    val location: GeoPointD
)

data class NavRoute(
    val geometry: List<GeoPointD>,
    val steps: List<RouteStep>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double
)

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
    val nextManeuver: ManeuverCode? = null,
    val nextDistanceMeters: Int? = null,
    val vehicleCursor: VehicleCursor = VehicleCursor.CAR,
    val isRerouting: Boolean = false,
    val vibrationLevel: Int = 0,
    val routeScreenCoords: List<Int>,
    val roadScreenPolylines: List<List<Int>>,
    val turnScreenPoint: Pair<Int, Int>?,
    val userScreenPoint: Pair<Int, Int> = 204 to 370
) {
    /**
     * Serializes ke JSON ringkas sesuai protocol/schema.md v2.
     * Secara otomatis memangkas jalan sekitar (`rd`) apabila ukuran UTF-8
     * melebihi batas aman 960 byte (limit Wear Engine P2P = 1024 byte).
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
            if (nextManeuver != null && nextDistanceMeters != null && nextDistanceMeters > 0) {
                put("nm", nextManeuver.code)
                put("nd", nextDistanceMeters)
            }
            put("veh", vehicleCursor.id)
            put("rr", if (isRerouting) 1 else 0)
            put("vib", vibrationLevel.coerceIn(0, 2))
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
