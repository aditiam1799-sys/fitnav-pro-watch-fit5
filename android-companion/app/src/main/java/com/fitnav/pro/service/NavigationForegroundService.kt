package com.fitnav.pro.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.fitnav.pro.cache.OfflineRouteCache
import com.fitnav.pro.gmaps.GoogleMapsNotificationListener
import com.fitnav.pro.maps.OsrmRouter
import com.fitnav.pro.maps.OverpassRoadFetcher
import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.ManeuverCode
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.NavSource
import com.fitnav.pro.model.RoadContextBundle
import com.fitnav.pro.model.RoutingProfile
import com.fitnav.pro.model.ThemeSchedule
import com.fitnav.pro.model.TripSummary
import com.fitnav.pro.model.VehicleCursor
import com.fitnav.pro.model.WatchNavPacket
import com.fitnav.pro.protocol.VectorProjector
import com.fitnav.pro.voice.VoiceGuidanceManager
import com.fitnav.pro.wear.WearEngineBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Foreground Service Hybrid v3 Pro:
 * - GPS + OSM Multi-Stop OSRM (Hindari Tol Motor) ATAU Google Maps Mirror
 * - Lane Guidance, ETLE Speed Camera Alert, OSM Maxspeed + Overspeed
 * - Auto Day/Night (18:00-06:00), Directional Haptics (Kiri 2x / Kanan 3x)
 * - Auto Off-Route Re-Routing + Offline Route Cache
 * - Pelacakan Statistik Perjalanan (TripSummary) + Mute & Stop dari jam
 */
class NavigationForegroundService : Service(), LocationListener {

    companion object {
        private const val CHANNEL_ID = "fitnav_active_nav"
        private const val NOTIF_ID = 5051
        private const val OFF_ROUTE_THRESHOLD_METERS = 45.0

        var activeSource: NavSource = NavSource.OSM
        var activeOsmRoute: NavRoute? = null
        var activeWaypoints: List<GeoPointD> = emptyList()
        var routingProfile: RoutingProfile = RoutingProfile.MOTORCYCLE_NO_TOLL
        var selectedVehicle: VehicleCursor = VehicleCursor.MOTORCYCLE
        var themeSchedule: ThemeSchedule = ThemeSchedule.AUTO
        var voiceEnabled: Boolean = true

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastPacketJson = MutableStateFlow<String?>(null)
        val lastPacketJson: StateFlow<String?> = _lastPacketJson.asStateFlow()

        private val _lastPacket = MutableStateFlow<WatchNavPacket?>(null)
        val lastPacket: StateFlow<WatchNavPacket?> = _lastPacket.asStateFlow()

        private val _lastLocation = MutableStateFlow<GeoPointD?>(null)
        val lastLocation: StateFlow<GeoPointD?> = _lastLocation.asStateFlow()

        private val _lastTripSummary = MutableStateFlow<TripSummary?>(null)
        val lastTripSummary: StateFlow<TripSummary?> = _lastTripSummary.asStateFlow()

        fun resolveNightTheme(schedule: ThemeSchedule = themeSchedule): Boolean {
            return when (schedule) {
                ThemeSchedule.DAY -> false
                ThemeSchedule.NIGHT -> true
                ThemeSchedule.AUTO -> {
                    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                    hour >= 18 || hour < 6
                }
            }
        }

        fun start(
            context: Context,
            source: NavSource,
            osmRoute: NavRoute? = null,
            waypoints: List<GeoPointD> = emptyList(),
            profile: RoutingProfile = RoutingProfile.MOTORCYCLE_NO_TOLL,
            vehicle: VehicleCursor = VehicleCursor.MOTORCYCLE,
            schedule: ThemeSchedule = ThemeSchedule.AUTO,
            voiceOn: Boolean = true
        ) {
            activeSource = source
            if (osmRoute != null) activeOsmRoute = osmRoute
            if (waypoints.isNotEmpty()) activeWaypoints = waypoints
            routingProfile = profile
            selectedVehicle = vehicle
            themeSchedule = schedule
            voiceEnabled = voiceOn

            val intent = Intent(context, NavigationForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NavigationForegroundService::class.java))
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var locationManager: LocationManager
    private lateinit var wearBridge: WearEngineBridge
    private lateinit var voiceGuidance: VoiceGuidanceManager
    private lateinit var offlineCache: OfflineRouteCache

    private val roadFetcher = OverpassRoadFetcher()
    private val osrmRouter = OsrmRouter()
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private var currentStepIdx = 0
    private var lastSentMs = 0L
    private var lastHapStage = 0
    private var lastValidHeadingDeg = 0.0
    private var lastKnownSpeedKmh = 0
    private var offRouteCount = 0
    private var isReroutingNow = false

    // Trip telemetry stats
    private var tripStartMs = 0L
    private var tripDistanceM = 0.0
    private var tripMaxSpeedKmh = 0
    private var prevTripPos: GeoPointD? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        voiceGuidance = VoiceGuidanceManager(this)
        offlineCache = OfflineRouteCache(this)
        wearBridge = WearEngineBridge.getInstance(this)
        wearBridge.discoverConnectedWatch()
        observeWatchCommandsAndGmaps()
        createNotificationChannel()
    }

    private fun observeWatchCommandsAndGmaps() {
        serviceScope.launch {
            wearBridge.stopRequests.collect {
                stopSelf()
            }
        }
        serviceScope.launch {
            wearBridge.isVoiceMuted.collect { muted ->
                voiceEnabled = !muted
                voiceGuidance.isEnabled = voiceEnabled
            }
        }
        // Push Google Maps Mirror updates immediately even while stationary.
        serviceScope.launch {
            GoogleMapsNotificationListener.liveNavState.collect { liveState ->
                if (!_isRunning.value || activeSource != NavSource.GMAPS || liveState == null) {
                    return@collect
                }
                val pos = _lastLocation.value ?: getLastKnownGeoPoint()
                emitGmapsMirrorUpdate(pos, lastValidHeadingDeg, speedKmh = lastKnownSpeedKmh)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun getLastKnownGeoPoint(): GeoPointD? {
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        val best = providers.mapNotNull { provider ->
            runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time } ?: return null
        return GeoPointD(best.latitude, best.longitude)
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // OSRM step 0 is the depart point; start tracking from step 1 when available.
        currentStepIdx = if ((activeOsmRoute?.steps?.size ?: 0) > 1) 1 else 0
        lastHapStage = 0
        offRouteCount = 0
        isReroutingNow = false
        tripStartMs = System.currentTimeMillis()
        tripDistanceM = 0.0
        tripMaxSpeedKmh = 0
        prevTripPos = null
        voiceGuidance.isEnabled = voiceEnabled
        wearBridge.setVoiceMuted(!voiceEnabled, notifyWatch = true)
        _isRunning.value = true

        activeOsmRoute?.let { offlineCache.saveRoute(it) }
        getLastKnownGeoPoint()?.let { seed ->
            if (_lastLocation.value == null) _lastLocation.value = seed
        }

        startForeground(NOTIF_ID, buildNotification("Menunggu sinyal GPS..."))

        runCatching {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                0f,
                this
            )
        }
        runCatching {
            locationManager.requestLocationUpdates(
                LocationManager.NETWORK_PROVIDER,
                5000L,
                10f,
                this
            )
        }

        if (activeSource == NavSource.GMAPS && GoogleMapsNotificationListener.liveNavState.value != null) {
            serviceScope.launch {
                emitGmapsMirrorUpdate(_lastLocation.value, lastValidHeadingDeg, speedKmh = 0)
            }
        }
        return START_STICKY
    }

    override fun onLocationChanged(location: Location) {
        val now = System.currentTimeMillis()
        if (now - lastSentMs < 900L) return
        lastSentMs = now
        voiceGuidance.isEnabled = voiceEnabled

        val userGeo = GeoPointD(location.latitude, location.longitude)
        _lastLocation.value = userGeo

        val prevPos = prevTripPos
        val movedMeters = if (prevPos != null) VectorProjector.haversineMeters(prevPos, userGeo) else 0.0
        val headingDeg = when {
            location.hasBearing() && (!location.hasSpeed() || location.speed >= 1.0f) -> {
                lastValidHeadingDeg = location.bearing.toDouble()
                lastValidHeadingDeg
            }
            prevPos != null && movedMeters >= 3.0 -> {
                lastValidHeadingDeg = computeBearingDeg(prevPos, userGeo)
                lastValidHeadingDeg
            }
            else -> lastValidHeadingDeg
        }
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6).roundToInt() else 0
        lastKnownSpeedKmh = speedKmh

        if (movedMeters in 1.5..250.0) {
            tripDistanceM += movedMeters
        }
        prevTripPos = userGeo
        if (speedKmh > tripMaxSpeedKmh) tripMaxSpeedKmh = speedKmh

        serviceScope.launch {
            if (activeSource == NavSource.GMAPS) {
                emitGmapsMirrorUpdate(userGeo, headingDeg, speedKmh)
            } else {
                val contextBundle = roadFetcher.getNearbyContext(userGeo, radiusMeters = 550)
                val speedLimitKmh = roadFetcher.resolveSpeedLimitNear(userGeo, contextBundle.ways)
                val cameraAhead = roadFetcher.findNearestCameraAhead(userGeo, headingDeg, contextBundle.cameras)
                val isNight = resolveNightTheme()

                if (cameraAhead != null) {
                    voiceGuidance.announceSpeedCamera(cameraAhead.first, cameraAhead.second)
                }

                val packet = buildOsmRoutePacket(
                    userGeo, headingDeg, speedKmh, speedLimitKmh, isNight, cameraAhead, contextBundle
                )
                if (packet != null) {
                    dispatchPacket(packet, cameraAhead)
                }
            }
        }
    }

    private suspend fun emitGmapsMirrorUpdate(
        userGeo: GeoPointD?,
        headingDeg: Double,
        speedKmh: Int
    ) {
        val contextBundle = if (userGeo != null) {
            roadFetcher.getNearbyContext(userGeo, radiusMeters = 550)
        } else {
            RoadContextBundle(emptyList(), emptyList())
        }
        val speedLimitKmh = if (userGeo != null) {
            roadFetcher.resolveSpeedLimitNear(userGeo, contextBundle.ways)
        } else {
            50
        }
        val cameraAhead = if (userGeo != null) {
            roadFetcher.findNearestCameraAhead(userGeo, headingDeg, contextBundle.cameras)
        } else {
            null
        }
        val isNight = resolveNightTheme()

        if (cameraAhead != null) {
            voiceGuidance.announceSpeedCamera(cameraAhead.first, cameraAhead.second)
        }

        val packet = buildGmapsMirrorPacket(
            userGeo = userGeo ?: GeoPointD(0.0, 0.0),
            headingDeg = headingDeg,
            speedKmh = speedKmh,
            speedLimitKmh = speedLimitKmh,
            isNight = isNight,
            cameraAhead = cameraAhead,
            bundle = contextBundle
        )
        dispatchPacket(packet, cameraAhead)
    }

    private fun dispatchPacket(packet: WatchNavPacket, cameraAhead: Pair<Int, Int>?) {
        _lastPacket.value = packet
        val compactJson = packet.toCompactJson(maxBytes = 960)
        _lastPacketJson.value = compactJson
        wearBridge.sendJsonPayload(compactJson)
        val camTag = if (cameraAhead != null) " · ETLE ${cameraAhead.first}m" else ""
        updateNotification(
            "${packet.distanceToTurnMeters} m · ${packet.streetName} (${packet.speedKmh}/${packet.speedLimitKmh} km/h$camTag)"
        )
    }

    private fun computeBearingDeg(from: GeoPointD, to: GeoPointD): Double {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    private suspend fun buildOsmRoutePacket(
        userGeo: GeoPointD,
        headingDeg: Double,
        speedKmh: Int,
        speedLimitKmh: Int,
        isNight: Boolean,
        cameraAhead: Pair<Int, Int>?,
        bundle: RoadContextBundle
    ): WatchNavPacket? {
        val route = activeOsmRoute ?: offlineCache.loadLastRoute()?.also { activeOsmRoute = it } ?: return null
        if (route.steps.isEmpty()) return null

        val distFromRoute = VectorProjector.minDistanceToPolylineMeters(userGeo, route.geometry)
        if (distFromRoute > OFF_ROUTE_THRESHOLD_METERS && !isReroutingNow) {
            offRouteCount++
            if (offRouteCount >= 3 && activeWaypoints.isNotEmpty()) {
                triggerAutoReroute(userGeo, activeWaypoints)
            }
        } else if (distFromRoute <= OFF_ROUTE_THRESHOLD_METERS) {
            offRouteCount = 0
        }

        if (currentStepIdx == 0 && route.steps.size > 1) {
            currentStepIdx = 1
        }
        currentStepIdx = currentStepIdx.coerceIn(0, route.steps.lastIndex)

        while (currentStepIdx < route.steps.lastIndex) {
            val distToCurr = VectorProjector.haversineMeters(userGeo, route.steps[currentStepIdx].location)
            if (distToCurr < 22.0) {
                currentStepIdx++
                lastHapStage = 0
            } else {
                break
            }
        }

        val step = route.steps[currentStepIdx]
        val nextStep = route.steps.getOrNull(currentStepIdx + 1)
        val distToTurn = VectorProjector.haversineMeters(userGeo, step.location).roundToInt()
        // In OSRM, step[k] holds distance/duration after turn k; step[k-1] leads into turn k.
        val remainingAfterTurnM = route.steps.drop(currentStepIdx).sumOf { it.distanceMeters }
        val remainingMeters = (distToTurn + remainingAfterTurnM).roundToInt()
        val prevStep = route.steps.getOrNull(currentStepIdx - 1)
        val currentLegSec = if (prevStep != null && prevStep.distanceMeters > 1.0) {
            prevStep.durationSeconds * (distToTurn / prevStep.distanceMeters).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        val remainingSec = currentLegSec + route.steps.drop(currentStepIdx).sumOf { it.durationSeconds }
        val etaMin = (remainingSec / 60.0).roundToInt().coerceAtLeast(1)
        val arrivalClock = formatArrivalClock(etaMin)

        voiceGuidance.announceTurnIfNeeded(currentStepIdx, step.maneuver, distToTurn, step.streetName)
        val isOverspeed = speedKmh > speedLimitKmh + 3
        if (isOverspeed) {
            voiceGuidance.announceOverspeed(speedLimitKmh)
        }

        val hapticCode = computeDirectionalHaptic(
            maneuver = step.maneuver,
            distMeters = distToTurn,
            isOverspeed = isOverspeed,
            hasCamera = cameraAhead != null && cameraAhead.first <= 220,
            isRerouting = isReroutingNow
        )

        val metersPerPixel = when {
            speedKmh > 55 -> 1.35
            distToTurn < 120 -> 0.65
            else -> 0.90
        }

        val projected = VectorProjector.projectFrame(
            userPos = userGeo,
            headingDeg = headingDeg,
            routeGeo = route.geometry,
            nearbyRoadsGeo = bundle.ways.map { it.points },
            nextTurnGeo = step.location,
            metersPerPixel = metersPerPixel
        )

        return WatchNavPacket(
            source = NavSource.OSM,
            maneuver = step.maneuver,
            distanceToTurnMeters = distToTurn,
            streetName = step.streetName,
            remainingMeters = remainingMeters,
            etaMinutes = etaMin,
            arrivalClock = arrivalClock,
            speedKmh = speedKmh,
            speedLimitKmh = speedLimitKmh,
            headingDeg = headingDeg.roundToInt(),
            isNightTheme = isNight,
            laneGuidance = if (distToTurn <= 300) step.laneGuidance else null,
            etleCameraAhead = cameraAhead,
            nextManeuver = nextStep?.maneuver,
            nextDistanceMeters = nextStep?.distanceMeters?.roundToInt(),
            remainingStops = activeWaypoints.size,
            vehicleCursor = selectedVehicle,
            isRerouting = isReroutingNow,
            hapticCode = hapticCode,
            routeScreenCoords = projected.routeCoords,
            roadScreenPolylines = projected.roadPolylines,
            turnScreenPoint = projected.turnPoint
        )
    }

    private fun triggerAutoReroute(currentPos: GeoPointD, remainingTargets: List<GeoPointD>) {
        isReroutingNow = true
        offRouteCount = 0
        voiceGuidance.announceRerouting()
        serviceScope.launch {
            val freshRoute = osrmRouter.fetchMultiStopRoute(
                waypoints = listOf(currentPos) + remainingTargets,
                profile = routingProfile
            )
            if (freshRoute != null) {
                activeOsmRoute = freshRoute
                offlineCache.saveRoute(freshRoute)
                currentStepIdx = if (freshRoute.steps.size > 1) 1 else 0
                lastHapStage = 0
            }
            isReroutingNow = false
        }
    }

    private fun buildGmapsMirrorPacket(
        userGeo: GeoPointD,
        headingDeg: Double,
        speedKmh: Int,
        speedLimitKmh: Int,
        isNight: Boolean,
        cameraAhead: Pair<Int, Int>?,
        bundle: RoadContextBundle
    ): WatchNavPacket {
        val gmaps = GoogleMapsNotificationListener.liveNavState.value
        val distToTurn = gmaps?.distanceToTurnMeters ?: 0
        val maneuver = gmaps?.maneuver ?: ManeuverCode.STRAIGHT
        val street = gmaps?.streetName ?: "Buka Google Maps & Mulai Rute"
        val rem = gmaps?.remainingMeters ?: 0
        val eta = gmaps?.etaMinutes ?: 1
        val arrivalClock = formatArrivalClock(eta)
        val isOverspeed = speedKmh > speedLimitKmh + 3

        val hapticCode = computeDirectionalHaptic(
            maneuver = maneuver,
            distMeters = distToTurn,
            isOverspeed = isOverspeed,
            hasCamera = cameraAhead != null && cameraAhead.first <= 220,
            isRerouting = false
        )

        val projected = VectorProjector.projectFrame(
            userPos = userGeo,
            headingDeg = headingDeg,
            routeGeo = emptyList(),
            nearbyRoadsGeo = bundle.ways.map { it.points },
            nextTurnGeo = null,
            metersPerPixel = 0.85
        )

        val syntheticRoute = buildSyntheticTurnGuide(maneuver, distToTurn)
        val syntheticTurnPt = if (maneuver != ManeuverCode.STRAIGHT) (204 to 240) else null

        return WatchNavPacket(
            source = NavSource.GMAPS,
            maneuver = maneuver,
            distanceToTurnMeters = distToTurn,
            streetName = street,
            remainingMeters = rem,
            etaMinutes = eta,
            arrivalClock = arrivalClock,
            speedKmh = speedKmh,
            speedLimitKmh = speedLimitKmh,
            headingDeg = headingDeg.roundToInt(),
            isNightTheme = isNight,
            etleCameraAhead = cameraAhead,
            vehicleCursor = selectedVehicle,
            isRerouting = false,
            hapticCode = hapticCode,
            routeScreenCoords = syntheticRoute,
            roadScreenPolylines = projected.roadPolylines,
            turnScreenPoint = syntheticTurnPt
        )
    }

    /**
     * Memetakan manuver & peringatan ke pola getar arah (Directional Haptics):
     * 1=Kiri (2x), 2=Kanan (3x), 3=ETLE/Overspeed (long), 4=Sampai, 5=Re-route
     */
    private fun computeDirectionalHaptic(
        maneuver: ManeuverCode,
        distMeters: Int,
        isOverspeed: Boolean,
        hasCamera: Boolean,
        isRerouting: Boolean
    ): Int {
        if (isRerouting) return 5
        if (isOverspeed || hasCamera) return 3
        if (maneuver == ManeuverCode.ARRIVE && distMeters <= 30) return 4

        val dirCode = when (maneuver) {
            ManeuverCode.LEFT, ManeuverCode.SLIGHT_LEFT, ManeuverCode.SHARP_LEFT -> 1
            ManeuverCode.RIGHT, ManeuverCode.SLIGHT_RIGHT, ManeuverCode.SHARP_RIGHT, ManeuverCode.UTURN -> 2
            else -> 0
        }
        if (dirCode == 0) return 0

        return when {
            distMeters <= 30 && lastHapStage < 2 -> {
                lastHapStage = 2
                dirCode
            }
            distMeters in 31..110 && lastHapStage < 1 -> {
                lastHapStage = 1
                dirCode
            }
            distMeters > 160 -> {
                lastHapStage = 0
                0
            }
            else -> 0
        }
    }

    private fun formatArrivalClock(etaMinutes: Int): String {
        val etaDate = Date(System.currentTimeMillis() + etaMinutes.coerceAtLeast(1) * 60_000L)
        return clockFormat.format(etaDate)
    }

    private fun buildSyntheticTurnGuide(maneuver: ManeuverCode, distMeters: Int): List<Int> {
        val turnY = (370 - (distMeters.coerceIn(20, 220) * 0.7)).roundToInt().coerceIn(210, 330)
        return when (maneuver) {
            ManeuverCode.LEFT, ManeuverCode.SHARP_LEFT -> listOf(204, 450, 204, turnY, 36, turnY)
            ManeuverCode.RIGHT, ManeuverCode.SHARP_RIGHT -> listOf(204, 450, 204, turnY, 372, turnY)
            ManeuverCode.SLIGHT_LEFT -> listOf(204, 450, 204, turnY, 110, turnY - 90)
            ManeuverCode.SLIGHT_RIGHT -> listOf(204, 450, 204, turnY, 298, turnY - 90)
            else -> listOf(204, 450, 204, 150)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        runCatching { locationManager.removeUpdates(this) }

        // Kirim Ringkasan Perjalanan ke Watch Fit 5 Pro jika jarak tempuh > 100 meter
        val elapsedMin = (((System.currentTimeMillis() - tripStartMs) / 60_000.0)).roundToInt().coerceAtLeast(1)
        if (tripDistanceM >= 100.0) {
            val avgKmh = ((tripDistanceM / 1000.0) / (elapsedMin / 60.0)).roundToInt()
            val summary = TripSummary(
                distanceMeters = tripDistanceM.roundToInt(),
                durationMinutes = elapsedMin,
                avgSpeedKmh = avgKmh,
                maxSpeedKmh = tripMaxSpeedKmh
            )
            _lastTripSummary.value = summary
            wearBridge.sendTripSummary(summary)
        } else {
            wearBridge.sendIdle(activeSource.wireValue)
        }

        // Keep shared WearEngineBridge singleton active for MainActivity.
        voiceGuidance.release()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FitNav Pro Navigasi Aktif",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FitNav Pro v3 → Watch Fit 5 Pro")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(content: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification(content))
    }
}
