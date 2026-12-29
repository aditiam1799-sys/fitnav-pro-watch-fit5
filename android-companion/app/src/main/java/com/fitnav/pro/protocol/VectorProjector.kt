package com.fitnav.pro.protocol

import com.fitnav.pro.model.GeoPointD
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Memproyeksikan koordinat GPS (WGS84 lat/lon) ke koordinat piksel layar
 * Huawei Watch Fit 5 Pro (408 x 480) secara heading-up + menghitung jarak keluar jalur (off-route).
 */
object VectorProjector {
    const val WATCH_W = 408
    const val WATCH_H = 480
    const val USER_X = 204
    const val USER_Y = 370

    private const val METERS_PER_DEG_LAT = 111_320.0

    data class ProjectedFrame(
        val routeCoords: List<Int>,
        val roadPolylines: List<List<Int>>,
        val turnPoint: Pair<Int, Int>?
    )

    fun projectFrame(
        userPos: GeoPointD,
        headingDeg: Double,
        routeGeo: List<GeoPointD>,
        nearbyRoadsGeo: List<List<GeoPointD>>,
        nextTurnGeo: GeoPointD?,
        metersPerPixel: Double = 0.85
    ): ProjectedFrame {
        val headingRad = Math.toRadians(headingDeg)
        val cosH = cos(headingRad)
        val sinH = sin(headingRad)
        val cosLat = cos(Math.toRadians(userPos.lat)).coerceAtLeast(0.1)

        fun toScreen(pt: GeoPointD): Pair<Double, Double> {
            val eastM = (pt.lon - userPos.lon) * METERS_PER_DEG_LAT * cosLat
            val northM = (pt.lat - userPos.lat) * METERS_PER_DEG_LAT

            val rightM = eastM * cosH - northM * sinH
            val forwardM = eastM * sinH + northM * cosH

            val sx = USER_X + (rightM / metersPerPixel)
            val sy = USER_Y - (forwardM / metersPerPixel)
            return sx to sy
        }

        val projectedRoute = projectAndSimplifyPolyline(
            points = routeGeo,
            projector = ::toScreen,
            epsilonPx = 4.0,
            maxPoints = 18
        )

        val scoredRoads = nearbyRoadsGeo.mapNotNull { road ->
            val simplified = projectAndSimplifyPolyline(
                points = road,
                projector = ::toScreen,
                epsilonPx = 5.0,
                maxPoints = 8
            )
            if (simplified.size < 4) {
                null
            } else {
                var minDist = Double.MAX_VALUE
                for (i in simplified.indices step 2) {
                    val d = hypot(
                        (simplified[i] - USER_X).toDouble(),
                        (simplified[i + 1] - USER_Y).toDouble()
                    )
                    if (d < minDist) minDist = d
                }
                minDist to simplified
            }
        }
            .sortedBy { it.first }
            .take(10)
            .map { it.second }

        val projectedTurn = nextTurnGeo?.let { tp ->
            val (sx, sy) = toScreen(tp)
            if (sx in -20.0..(WATCH_W + 20.0) && sy in -20.0..(WATCH_H + 20.0)) {
                sx.roundToInt().coerceIn(0, WATCH_W) to sy.roundToInt().coerceIn(0, WATCH_H)
            } else {
                null
            }
        }

        return ProjectedFrame(
            routeCoords = projectedRoute,
            roadPolylines = scoredRoads,
            turnPoint = projectedTurn
        )
    }

    /**
     * Menghitung jarak tegak lurus terpendek (meter) dari posisi pengguna ke sebuah polyline.
     * Dipakai untuk: (1) Deteksi keluar jalur (Auto Re-Route > 45 m), (2) Mencocokkan jalan terdekat untuk maxspeed.
     */
    fun minDistanceToPolylineMeters(point: GeoPointD, polyline: List<GeoPointD>): Double {
        if (polyline.isEmpty()) return Double.MAX_VALUE
        if (polyline.size == 1) return haversineMeters(point, polyline[0])

        val cosLat = cos(Math.toRadians(point.lat)).coerceAtLeast(0.1)
        var minMeters = Double.MAX_VALUE

        for (i in 0 until polyline.lastIndex) {
            val a = polyline[i]
            val b = polyline[i + 1]
            val ax = (a.lon - point.lon) * METERS_PER_DEG_LAT * cosLat
            val ay = (a.lat - point.lat) * METERS_PER_DEG_LAT
            val bx = (b.lon - point.lon) * METERS_PER_DEG_LAT * cosLat
            val by = (b.lat - point.lat) * METERS_PER_DEG_LAT

            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq <= 1e-6) 0.0 else (-(ax * dx + ay * dy) / lenSq).coerceIn(0.0, 1.0)
            val projX = ax + t * dx
            val projY = ay + t * dy
            val dist = hypot(projX, projY)
            if (dist < minMeters) {
                minMeters = dist
            }
        }
        return minMeters
    }

    private fun projectAndSimplifyPolyline(
        points: List<GeoPointD>,
        projector: (GeoPointD) -> Pair<Double, Double>,
        epsilonPx: Double,
        maxPoints: Int
    ): List<Int> {
        if (points.size < 2) return emptyList()

        val margin = 80.0
        val screenPts = points.map(projector)

        val visible = ArrayList<Pair<Double, Double>>()
        for (i in 0 until screenPts.lastIndex) {
            val a = screenPts[i]
            val b = screenPts[i + 1]
            val aIn = isNearViewport(a, margin)
            val bIn = isNearViewport(b, margin)
            if (aIn || bIn || segmentCrossesViewport(a, b, margin)) {
                if (visible.isEmpty() || visible.last() != a) {
                    visible.add(a)
                }
                visible.add(b)
            }
        }
        if (visible.size < 2) return emptyList()

        val simplified = douglasPeucker(visible, epsilonPx)
        val capped = if (simplified.size > maxPoints) simplified.take(maxPoints) else simplified

        val flat = ArrayList<Int>(capped.size * 2)
        for ((x, y) in capped) {
            flat.add(x.roundToInt().coerceIn(-40, WATCH_W + 40))
            flat.add(y.roundToInt().coerceIn(-40, WATCH_H + 40))
        }
        return flat
    }

    private fun isNearViewport(p: Pair<Double, Double>, margin: Double): Boolean {
        return p.first >= -margin && p.first <= WATCH_W + margin &&
            p.second >= -margin && p.second <= WATCH_H + margin
    }

    private fun segmentCrossesViewport(
        a: Pair<Double, Double>,
        b: Pair<Double, Double>,
        margin: Double
    ): Boolean {
        val minX = minOf(a.first, b.first)
        val maxX = maxOf(a.first, b.first)
        val minY = minOf(a.second, b.second)
        val maxY = maxOf(a.second, b.second)
        return maxX >= -margin && minX <= WATCH_W + margin &&
            maxY >= -margin && minY <= WATCH_H + margin
    }

    private fun douglasPeucker(
        pts: List<Pair<Double, Double>>,
        epsilon: Double
    ): List<Pair<Double, Double>> {
        if (pts.size <= 2) return pts
        var maxDist = 0.0
        var index = 0
        val start = pts.first()
        val end = pts.last()

        for (i in 1 until pts.lastIndex) {
            val d = perpendicularDistance(pts[i], start, end)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }

        return if (maxDist > epsilon) {
            val left = douglasPeucker(pts.subList(0, index + 1), epsilon)
            val right = douglasPeucker(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }

    private fun perpendicularDistance(
        p: Pair<Double, Double>,
        a: Pair<Double, Double>,
        b: Pair<Double, Double>
    ): Double {
        val dx = b.first - a.first
        val dy = b.second - a.second
        if (dx == 0.0 && dy == 0.0) {
            return hypot(p.first - a.first, p.second - a.second)
        }
        val num = abs(dy * p.first - dx * p.second + b.first * a.second - b.second * a.first)
        return num / hypot(dx, dy)
    }

    fun haversineMeters(a: GeoPointD, b: GeoPointD): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val sinLat = sin(dLat / 2)
        val sinLon = sin(dLon / 2)
        val h = sinLat * sinLat +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sinLon * sinLon
        return 2 * r * kotlin.math.asin(kotlin.math.sqrt(h.coerceIn(0.0, 1.0)))
    }
}
