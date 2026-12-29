package com.fitnav.pro.maps

import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.SearchPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Mengurai lokasi yang dibagikan langsung dari Google Maps ("Share -> FitNav Pro")
 * atau tautan `geo:lat,lon?q=...` dari WhatsApp / browser.
 * Mendukung link pendek `maps.app.goo.gl` dengan mengikuti HTTP redirect.
 */
class GoogleMapsLinkResolver(
    private val client: OkHttpClient = OkHttpClient.Builder().followRedirects(true).build(),
    private val geocoder: NominatimGeocoder = NominatimGeocoder(client)
) {
    private val urlRegex = Regex("""https?://\S+""")
    private val atCoordRegex = Regex("""@(-?\d+\.\d+),(-?\d+\.\d+)""")
    private val bangCoordRegex = Regex("""!3d(-?\d+\.\d+)!4d(-?\d+\.\d+)""")
    private val queryCoordRegex = Regex("""[?&](?:q|query|ll)=(-?\d+\.\d+),(-?\d+\.\d+)""")
    private val geoSchemeRegex = Regex("""geo:(-?\d+\.\d+),(-?\d+\.\d+)""")

    suspend fun resolveSharedText(sharedText: String): SearchPlace? = withContext(Dispatchers.IO) {
        val trimmed = sharedText.trim()
        if (trimmed.isBlank()) return@withContext null

        // 1. Cek langsung format geo:lat,lon
        geoSchemeRegex.find(trimmed)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null) {
                return@withContext SearchPlace(
                    displayName = trimmed,
                    shortName = "Lokasi Dibagikan",
                    point = GeoPointD(lat, lon)
                )
            }
        }

        // 2. Cek URL (mis. https://maps.app.goo.gl/xxxxx)
        val url = urlRegex.find(trimmed)?.value
        val labelHint = trimmed.replace(urlRegex, "").trim().ifBlank { "Tujuan Google Maps" }

        if (url != null) {
            extractCoordsFromUrl(url)?.let { pt ->
                return@withContext SearchPlace(labelHint, labelHint.take(28), pt)
            }

            // Ikuti redirect shortlink maps.app.goo.gl -> URL Google Maps lengkap
            val resolvedUrl = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "FitNavPro-HuaweiWatchFit5/3.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    resp.request.url.toString()
                }
            }.getOrNull()

            if (resolvedUrl != null) {
                extractCoordsFromUrl(resolvedUrl)?.let { pt ->
                    return@withContext SearchPlace(labelHint, labelHint.take(28), pt)
                }
            }
        }

        // 3. Fallback: cari teks alamat via OpenStreetMap Nominatim
        if (labelHint.length >= 3 && labelHint != "Tujuan Google Maps") {
            geocoder.search(labelHint, limit = 1).firstOrNull()
        } else {
            null
        }
    }

    private fun extractCoordsFromUrl(url: String): GeoPointD? {
        for (regex in listOf(bangCoordRegex, atCoordRegex, queryCoordRegex)) {
            val match = regex.find(url) ?: continue
            val lat = match.groupValues[1].toDoubleOrNull()
            val lon = match.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null) {
                return GeoPointD(lat, lon)
            }
        }
        return null
    }
}
