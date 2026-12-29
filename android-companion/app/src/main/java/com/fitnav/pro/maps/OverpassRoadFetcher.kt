package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.OsmRoadWay
import com.fitnav.pro.model.RoadContextBundle
import com.fitnav.pro.model.SpeedCameraNode
import com.fitnav.pro.protocol.VectorProjector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mengambil jaringan jalan sekitar + tag `maxspeed` (batas kecepatan) + titik kamera
 * ETLE / Speed Camera (`highway=speed_camera`) dari OpenStreetMap Overpass API
 * dalam satu kueri dengan caching spasial (refresh tiap berpindah > 350 m).
 */
class OverpassRoadFetcher(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpoint: String = "https://overpass-api.de/api/interpreter"
) {
    private var lastFetchCenter: GeoPointD? = null
    private var cachedBundle: RoadContextBundle = RoadContextBundle(emptyList(), emptyList())

    suspend fun getNearbyContext(
        center: GeoPointD,
        radiusMeters: Int = 600
    ): RoadContextBundle = withContext(Dispatchers.IO) {
        val prev = lastFetchCenter
        if (prev != null && VectorProjector.haversineMeters(prev, center) < 350.0) {
            return@withContext cachedBundle
        }

        val query = """
            [out:json][timeout:10];
            (
              way["highway"~"^(motorway|trunk|primary|secondary|tertiary|residential|unclassified|service)$"](around:$radiusMeters,${center.lat},${center.lon});
              node["highway"="speed_camera"](around:${radiusMeters + 250},${center.lat},${center.lon});
            );
            out tags geom;
        """.trimIndent()

        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "FitNavPro-HuaweiWatchFit5/3.0")
            .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use cachedBundle
                val root = JSONObject(resp.body?.string().orEmpty())
                val elements = root.optJSONArray("elements") ?: return@use cachedBundle
                val ways = ArrayList<OsmRoadWay>()
                val cameras = ArrayList<SpeedCameraNode>()

                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val type = el.optString("type")
                    val tags = el.optJSONObject("tags")

                    if (type == "node" && tags?.optString("highway") == "speed_camera") {
                        val lat = el.optDouble("lat", Double.NaN)
                        val lon = el.optDouble("lon", Double.NaN)
                        if (!lat.isNaN() && !lon.isNaN()) {
                            val lim = parseSpeedLimit(tags.optString("maxspeed"), "secondary")
                            cameras.add(SpeedCameraNode(GeoPointD(lat, lon), lim))
                        }
                        continue
                    }

                    val geom = el.optJSONArray("geometry") ?: continue
                    val poly = ArrayList<GeoPointD>(geom.length())
                    for (j in 0 until geom.length()) {
                        val pt = geom.getJSONObject(j)
                        poly.add(GeoPointD(pt.getDouble("lat"), pt.getDouble("lon")))
                    }
                    if (poly.size >= 2) {
                        val maxSpeed = parseSpeedLimit(
                            maxSpeedRaw = tags?.optString("maxspeed").orEmpty(),
                            highwayType = tags?.optString("highway").orEmpty()
                        )
                        ways.add(OsmRoadWay(points = poly, maxSpeedKmh = maxSpeed))
                    }
                }
                lastFetchCenter = center
                cachedBundle = RoadContextBundle(ways = ways, cameras = cameras)
                cachedBundle
            }
        }.getOrElse { cachedBundle }
    }

    fun resolveSpeedLimitNear(userPos: GeoPointD, ways: List<OsmRoadWay>): Int {
        if (ways.isEmpty()) return 50
        var bestDist = Double.MAX_VALUE
        var bestLimit = 50
        for (way in ways) {
            val d = VectorProjector.minDistanceToPolylineMeters(userPos, way.points)
            if (d < bestDist) {
                bestDist = d
                bestLimit = way.maxSpeedKmh
            }
        }
        return if (bestDist <= 65.0) bestLimit else 50
    }

    /**
     * Mencari kamera ETLE / Speed Camera terdekat di depan arah kendaraan (maks 350 m).
     */
    fun findNearestCameraAhead(
        userPos: GeoPointD,
        headingDeg: Double,
        cameras: List<SpeedCameraNode>,
        maxRangeMeters: Double = 350.0
    ): Pair<Int, Int>? {
        if (cameras.isEmpty()) return null
        val rad = Math.toRadians(headingDeg)
        val fwdEast = sin(rad)
        val fwdNorth = cos(rad)
        val cosLat = cos(Math.toRadians(userPos.lat)).coerceAtLeast(0.1)

        var bestDist = Double.MAX_VALUE
        var bestLimit = 50

        for (cam in cameras) {
            val eastM = (cam.location.lon - userPos.lon) * 111_320.0 * cosLat
            val northM = (cam.location.lat - userPos.lat) * 111_320.0
            val along = eastM * fwdEast + northM * fwdNorth
            val lateral = kotlin.math.abs(eastM * fwdNorth - northM * fwdEast)
            if (along in 15.0..maxRangeMeters && lateral <= 45.0 && along < bestDist) {
                bestDist = along
                bestLimit = cam.maxSpeedKmh
            }
        }
        return if (bestDist < Double.MAX_VALUE) bestDist.toInt() to bestLimit else null
    }

    private fun parseSpeedLimit(maxSpeedRaw: String, highwayType: String): Int {
        val digits = Regex("""\d+""").find(maxSpeedRaw)?.value?.toIntOrNull()
        if (digits != null && digits in 20..120) return digits
        return when (highwayType) {
            "motorway" -> 80
            "trunk", "primary" -> 60
            "secondary", "tertiary" -> 50
            "residential", "unclassified" -> 30
            "service" -> 20
            else -> 50
        }
    }
}
