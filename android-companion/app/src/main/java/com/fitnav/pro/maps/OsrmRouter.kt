package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.ManeuverCode
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.RouteStep
import com.fitnav.pro.model.RoutingProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Mesin routing turn-by-turn OpenStreetMap OSRM v3 Pro:
 * - Mendukung hingga 5 titik singgah (multi-stop waypoints)
 * - Mendukung mode Motor Hindari Tol (`exclude=motorway`)
 * - Mengekstrak Lane Guidance (`intersections[0].lanes`) ke format ringkas `"L|S|R*"`
 */
class OsrmRouter(
    private val client: OkHttpClient = OkHttpClient(),
    private val baseUrl: String = "https://router.project-osrm.org"
) {
    suspend fun fetchRoute(
        origin: GeoPointD,
        destination: GeoPointD,
        profile: RoutingProfile = RoutingProfile.MOTORCYCLE_NO_TOLL
    ): NavRoute? = fetchMultiStopRoute(listOf(origin, destination), profile)

    suspend fun fetchMultiStopRoute(
        waypoints: List<GeoPointD>,
        profile: RoutingProfile = RoutingProfile.MOTORCYCLE_NO_TOLL
    ): NavRoute? = withContext(Dispatchers.IO) {
        if (waypoints.size < 2) return@withContext null

        val coordPath = waypoints.joinToString(";") { "${it.lon},${it.lat}" }
        if (profile.excludeMotorway) {
            val noToll = requestOsrmRoute(coordPath, profile.osrmProfile, excludeMotorway = true)
            if (noToll != null) return@withContext noToll
            // Public OSRM servers often reject exclude=motorway; fall back and flag it.
            return@withContext requestOsrmRoute(coordPath, profile.osrmProfile, excludeMotorway = false)
                ?.copy(tollExclusionApplied = false)
        }
        requestOsrmRoute(coordPath, profile.osrmProfile, excludeMotorway = false)
    }

    private fun requestOsrmRoute(
        coordPath: String,
        osrmProfile: String,
        excludeMotorway: Boolean
    ): NavRoute? = runCatching {
        val excludeParam = if (excludeMotorway) "&exclude=motorway" else ""
        val url = "$baseUrl/route/v1/$osrmProfile/$coordPath" +
            "?overview=full&geometries=geojson&steps=true$excludeParam"

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "FitNavPro-HuaweiWatchFit5/3.0")
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val root = JSONObject(resp.body?.string().orEmpty())
            val routes = root.optJSONArray("routes") ?: return@use null
            if (routes.length() == 0) return@use null

            val routeObj = routes.getJSONObject(0)
            val coords = routeObj.getJSONObject("geometry").getJSONArray("coordinates")
            val geometry = ArrayList<GeoPointD>(coords.length())
            for (i in 0 until coords.length()) {
                val c = coords.getJSONArray(i)
                geometry.add(GeoPointD(lat = c.getDouble(1), lon = c.getDouble(0)))
            }

            val stepsOut = ArrayList<RouteStep>()
            val legs = routeObj.optJSONArray("legs")
            if (legs != null) {
                for (l in 0 until legs.length()) {
                    val steps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                    var prevStepLanes: String? = null
                    for (s in 0 until steps.length()) {
                        val stepObj = steps.getJSONObject(s)
                        val maneuverObj = stepObj.getJSONObject("maneuver")
                        val locArr = maneuverObj.getJSONArray("location")
                        val street = stepObj.optString("name").ifBlank { "Jalan tanpa nama" }
                        val intersections = stepObj.optJSONArray("intersections")
                        val approachLanes = prevStepLanes ?: extractLaneGuidance(intersections, useLast = false)
                        prevStepLanes = extractLaneGuidance(intersections, useLast = true)
                        stepsOut.add(
                            RouteStep(
                                maneuver = mapOsrmManeuver(
                                    type = maneuverObj.optString("type"),
                                    modifier = maneuverObj.optString("modifier")
                                ),
                                streetName = street,
                                distanceMeters = stepObj.optDouble("distance", 0.0),
                                durationSeconds = stepObj.optDouble("duration", 0.0),
                                location = GeoPointD(
                                    lat = locArr.getDouble(1),
                                    lon = locArr.getDouble(0)
                                ),
                                laneGuidance = approachLanes
                            )
                        )
                    }
                }
            }

            NavRoute(
                geometry = geometry,
                steps = stepsOut,
                totalDistanceMeters = routeObj.optDouble("distance", 0.0),
                totalDurationSeconds = routeObj.optDouble("duration", 0.0),
                tollExclusionApplied = true
            )
        }
    }.getOrNull()

    private fun extractLaneGuidance(intersections: JSONArray?, useLast: Boolean): String? {
        if (intersections == null || intersections.length() == 0) return null
        val idx = if (useLast) intersections.length() - 1 else 0
        val lanes = intersections.getJSONObject(idx).optJSONArray("lanes") ?: return null
        if (lanes.length() < 2) return null

        val tokens = ArrayList<String>(lanes.length())
        for (i in 0 until minOf(lanes.length(), 5)) {
            val lane = lanes.getJSONObject(i)
            val valid = lane.optBoolean("valid", false)
            val indications = lane.optJSONArray("indications")
            val primary = indications?.optString(0).orEmpty()
            val code = when (primary) {
                "left", "sharp left" -> "L"
                "slight left" -> "SL"
                "right", "sharp right" -> "R"
                "slight right" -> "SR"
                "uturn" -> "U"
                else -> "S"
            }
            tokens.add(if (valid) "$code*" else code)
        }
        return tokens.joinToString("|")
    }

    private fun mapOsrmManeuver(type: String, modifier: String): ManeuverCode {
        if (type == "arrive") return ManeuverCode.ARRIVE
        if (type == "roundabout" || type == "rotary") return ManeuverCode.ROUNDABOUT
        return when (modifier) {
            "left" -> ManeuverCode.LEFT
            "right" -> ManeuverCode.RIGHT
            "slight left" -> ManeuverCode.SLIGHT_LEFT
            "slight right" -> ManeuverCode.SLIGHT_RIGHT
            "sharp left" -> ManeuverCode.SHARP_LEFT
            "sharp right" -> ManeuverCode.SHARP_RIGHT
            "uturn" -> ManeuverCode.UTURN
            else -> ManeuverCode.STRAIGHT
        }
    }
}
