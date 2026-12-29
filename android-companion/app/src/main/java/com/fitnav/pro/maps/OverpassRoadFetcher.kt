package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.OsmRoadWay
import com.fitnav.pro.protocol.VectorProjector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Mengambil jaringan jalan sekitar + tag `maxspeed` (batas kecepatan) dari OpenStreetMap
 * Overpass API dengan caching spasial (refresh tiap berpindah > 350 m).
 */
class OverpassRoadFetcher(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpoint: String = "https://overpass-api.de/api/interpreter"
) {
    private var lastFetchCenter: GeoPointD? = null
    private var cachedWays: List<OsmRoadWay> = emptyList()

    suspend fun getNearbyRoads(
        center: GeoPointD,
        radiusMeters: Int = 600
    ): List<OsmRoadWay> = withContext(Dispatchers.IO) {
        val prev = lastFetchCenter
        if (prev != null && VectorProjector.haversineMeters(prev, center) < 350.0) {
            return@withContext cachedWays
        }

        val query = """
            [out:json][timeout:10];
            way["highway"~"^(motorway|trunk|primary|secondary|tertiary|residential|unclassified|service)$"](around:$radiusMeters,${center.lat},${center.lon});
            out tags geom;
        """.trimIndent()

        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "FitNavPro-HuaweiWatchFit5/2.0")
            .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use cachedWays
                val root = JSONObject(resp.body?.string().orEmpty())
                val elements = root.optJSONArray("elements") ?: return@use cachedWays
                val ways = ArrayList<OsmRoadWay>(elements.length())
                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val geom = el.optJSONArray("geometry") ?: continue
                    val poly = ArrayList<GeoPointD>(geom.length())
                    for (j in 0 until geom.length()) {
                        val pt = geom.getJSONObject(j)
                        poly.add(GeoPointD(pt.getDouble("lat"), pt.getDouble("lon")))
                    }
                    if (poly.size >= 2) {
                        val tags = el.optJSONObject("tags")
                        val maxSpeed = parseSpeedLimit(
                            maxSpeedRaw = tags?.optString("maxspeed").orEmpty(),
                            highwayType = tags?.optString("highway").orEmpty()
                        )
                        ways.add(OsmRoadWay(points = poly, maxSpeedKmh = maxSpeed))
                    }
                }
                lastFetchCenter = center
                cachedWays = ways
                ways
            }
        }.getOrElse { cachedWays }
    }

    /**
     * Menentukan batas kecepatan (km/jam) dari jalan terdekat dengan posisi GPS pengguna.
     */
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

    private fun parseSpeedLimit(maxSpeedRaw: String, highwayType: String): Int {
        val digits = Regex("""\d+""").find(maxSpeedRaw)?.value?.toIntOrNull()
        if (digits != null && digits in 20..120) {
            return digits
        }
        // Default batas kecepatan jalan perkotaan/antar-kota Indonesia (Permenhub 111/2015)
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
