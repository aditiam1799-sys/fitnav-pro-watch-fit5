package com.fitnav.pro.cache

import android.content.Context
import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.ManeuverCode
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.RouteStep
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Cache rute aktif ke penyimpanan lokal Android agar navigasi & peta vektor
 * tetap berjalan mulus saat melewati terowongan, pegunungan, atau daerah tanpa sinyal.
 */
class OfflineRouteCache(context: Context) {
    private val cacheFile = File(context.filesDir, "fitnav_active_route_v3.json")

    fun saveRoute(route: NavRoute) {
        runCatching {
            val root = JSONObject().apply {
                put("dist", route.totalDistanceMeters)
                put("dur", route.totalDurationSeconds)
                put("geom", JSONArray().apply {
                    route.geometry.forEach { pt ->
                        put(JSONArray().put(pt.lat).put(pt.lon))
                    }
                })
                put("steps", JSONArray().apply {
                    route.steps.forEach { s ->
                        put(JSONObject().apply {
                            put("m", s.maneuver.code)
                            put("st", s.streetName)
                            put("d", s.distanceMeters)
                            put("dur", s.durationSeconds)
                            put("lat", s.location.lat)
                            put("lon", s.location.lon)
                            if (s.laneGuidance != null) put("ln", s.laneGuidance)
                        })
                    }
                })
            }
            cacheFile.writeText(root.toString())
        }
    }

    fun loadLastRoute(): NavRoute? = runCatching {
        if (!cacheFile.exists()) return@runCatching null
        val root = JSONObject(cacheFile.readText())
        val geomArr = root.getJSONArray("geom")
        val geom = ArrayList<GeoPointD>(geomArr.length())
        for (i in 0 until geomArr.length()) {
            val pair = geomArr.getJSONArray(i)
            geom.add(GeoPointD(pair.getDouble(0), pair.getDouble(1)))
        }
        val stepsArr = root.getJSONArray("steps")
        val steps = ArrayList<RouteStep>(stepsArr.length())
        for (i in 0 until stepsArr.length()) {
            val s = stepsArr.getJSONObject(i)
            val codeStr = s.optString("m", "S")
            val man = ManeuverCode.entries.firstOrNull { it.code == codeStr } ?: ManeuverCode.STRAIGHT
            steps.add(
                RouteStep(
                    maneuver = man,
                    streetName = s.optString("st", "Jalan"),
                    distanceMeters = s.optDouble("d", 0.0),
                    durationSeconds = s.optDouble("dur", 0.0),
                    location = GeoPointD(s.getDouble("lat"), s.getDouble("lon")),
                    laneGuidance = s.optString("ln").takeIf { it.isNotBlank() }
                )
            )
        }
        NavRoute(
            geometry = geom,
            steps = steps,
            totalDistanceMeters = root.optDouble("dist", 0.0),
            totalDurationSeconds = root.optDouble("dur", 0.0)
        )
    }.getOrNull()
}
