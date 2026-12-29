package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.QuickPoiCategory
import com.fitnav.pro.model.SearchPlace
import com.fitnav.pro.protocol.VectorProjector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Pencari POI terdekat 1-ketuk khas Indonesia via Overpass API:
 * SPBU, SPKLU EV, Masjid, ATM, Bengkel, RS/Apotek, & Parkir.
 */
class QuickPoiFinder(
    private val client: OkHttpClient = OkHttpClient(),
    private val endpoint: String = "https://overpass-api.de/api/interpreter"
) {
    suspend fun findNearby(
        center: GeoPointD,
        category: QuickPoiCategory,
        radiusMeters: Int = 3000
    ): List<SearchPlace> = withContext(Dispatchers.IO) {
        val query = """
            [out:json][timeout:10];
            (
              node${category.osmFilter}(around:$radiusMeters,${center.lat},${center.lon});
              way${category.osmFilter}(around:$radiusMeters,${center.lat},${center.lon});
            );
            out center 10;
        """.trimIndent()

        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", "FitNavPro-HuaweiWatchFit5/3.0")
            .post("data=$query".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val elements = root.optJSONArray("elements") ?: return@use emptyList()
                val found = ArrayList<Pair<Double, SearchPlace>>()

                for (i in 0 until elements.length()) {
                    val el = elements.getJSONObject(i)
                    val lat = if (el.has("lat")) el.getDouble("lat") else el.optJSONObject("center")?.optDouble("lat")
                    val lon = if (el.has("lon")) el.getDouble("lon") else el.optJSONObject("center")?.optDouble("lon")
                    if (lat == null || lon == null) continue

                    val tags = el.optJSONObject("tags")
                    val name = tags?.optString("name")?.takeIf { it.isNotBlank() }
                        ?: tags?.optString("brand")?.takeIf { it.isNotBlank() }
                        ?: category.label
                    val pt = GeoPointD(lat, lon)
                    val distM = VectorProjector.haversineMeters(center, pt)
                    val distLabel = if (distM >= 1000) String.format("%.1f km", distM / 1000.0) else "${distM.toInt()} m"

                    found.add(
                        distM to SearchPlace(
                            displayName = "$name ($distLabel)",
                            shortName = "$name · $distLabel",
                            point = pt
                        )
                    )
                }
                found.sortedBy { it.first }.take(5).map { it.second }
            }
        }.getOrElse { emptyList() }
    }
}
