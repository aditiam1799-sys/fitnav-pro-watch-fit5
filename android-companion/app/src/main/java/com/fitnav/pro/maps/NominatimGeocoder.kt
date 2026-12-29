package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.SearchPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/**
 * Pencarian alamat & POI menggunakan OpenStreetMap Nominatim (gratis, tanpa API key).
 * Diprioritaskan untuk wilayah Indonesia (`countrycodes=id`).
 */
class NominatimGeocoder(
    private val client: OkHttpClient = OkHttpClient()
) {
    suspend fun search(query: String, limit: Int = 5): List<SearchPlace> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", trimmed)
            .addQueryParameter("format", "json")
            .addQueryParameter("addressdetails", "1")
            .addQueryParameter("countrycodes", "id")
            .addQueryParameter("limit", limit.toString())
            .build()

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "FitNavPro-HuaweiWatchFit5/1.0 (Indonesia)")
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                val arr = JSONArray(body)
                val results = ArrayList<SearchPlace>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val displayName = obj.optString("display_name")
                    val shortName = obj.optString("name").ifBlank {
                        displayName.substringBefore(",").trim()
                    }
                    results.add(
                        SearchPlace(
                            displayName = displayName,
                            shortName = shortName,
                            point = GeoPointD(
                                lat = obj.getString("lat").toDouble(),
                                lon = obj.getString("lon").toDouble()
                            )
                        )
                    )
                }
                results
            }
        }.getOrElse { emptyList() }
    }
}
