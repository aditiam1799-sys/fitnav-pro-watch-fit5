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
import com.fitnav.pro.gmaps.GoogleMapsNotificationListener
import com.fitnav.pro.maps.OsrmRouter
import com.fitnav.pro.maps.OverpassRoadFetcher
import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.ManeuverCode
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.NavSource
import com.fitnav.pro.model.OsmRoadWay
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
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Foreground Service Hybrid dengan fitur lengkap GNavi:
 * - GPS + OSM OSRM routing ATAU Google Maps Mirror
 * - Batas kecepatan jalan dari OSM Overpass (`maxspeed`) + peringatan overspeed
 * - Deteksi keluar jalur otomatis (> 45 m selama 3 detik) -> Auto Re-Route OSRM
 * - Panduan suara TTS Bahasa Indonesia (bisa di-mute)
 * - Menerima perintah Stop (`×`) langsung dari Watch Fit 5 Pro
 */
class NavigationForegroundService : Service(), LocationListener {

    companion object {
        private const val CHANNEL_ID = "fitnav_active_nav"
        private const val NOTIF_ID = 5051
        private const val OFF_ROUTE_THRESHOLD_METERS = 45.0

        var activeSource: NavSource = NavSource.OSM
        var activeOsmRoute: NavRoute? = null
        var activeDestination: GeoPointD? = null
        var selectedVehicle: VehicleCursor = VehicleCursor.CAR
        var voiceEnabled: Boolean = true

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastPacketJson = MutableStateFlow<String?>(null)
        val lastPacketJson: StateFlow<String?> = _lastPacketJson.asStateFlow()

        private val _lastPacket = MutableStateFlow<WatchNavPacket?>(null)
        val lastPacket: StateFlow<WatchNavPacket?> = _lastPacket.asStateFlow()

        private val _lastLocation = MutableStateFlow<GeoPointD?>(null)
        val lastLocation: StateFlow<GeoPointD?> = _lastLocation.asStateFlow()

        fun start(
            context: Context,
            source: NavSource,
            osmRoute: NavRoute? = null,
            destination: GeoPointD? = null,
            vehicle: VehicleCursor = VehicleCursor.CAR,
            voiceOn: Boolean = true
        ) {
            activeSource = source
            if (osmRoute != null) activeOsmRoute = osmRoute
            if (destination != null) activeDestination = destination
            selectedVehicle = vehicle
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

    private val roadFetcher = OverpassRoadFetcher()
    private val osrmRouter = OsrmRouter()
    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private var currentStepIdx = 0
    private var lastSentMs = 0L
    private var lastVibStage = 0
    private var offRouteCount = 0
    private var isReroutingNow = false

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        voiceGuidance = VoiceGuidanceManager(this)
        wearBridge = WearEngineBridge(
            context = this,
            onStopRequestedFromWatch = { stopSelf() }
        )
        wearBridge.discoverConnectedWatch()
        createNotificationChannel()
    }

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentStepIdx = 0
        lastVibStage = 0
        offRouteCount = 0
        isReroutingNow = false
        voiceGuidance.isEnabled = voiceEnabled
        _isRunning.value = true

        startForeground(NOTIF_ID, buildNotification("Menunggu sinyal GPS..."))

        runCatching {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                1000L,
                2f,
                this
            )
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

        val headingDeg = if (location.hasBearing()) location.bearing.toDouble() else 0.0
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6).roundToInt() else 0

        serviceScope.launch {
            val nearbyWays = roadFetcher.getNearbyRoads(userGeo, radiusMeters = 550)
            val speedLimitKmh = roadFetcher.resolveSpeedLimitNear(userGeo, nearbyWays)

            val packet = if (activeSource == NavSource.GMAPS) {
                buildGmapsMirrorPacket(userGeo, headingDeg, speedKmh, speedLimitKmh, nearbyWays)
            } else {
                buildOsmRoutePacket(userGeo, headingDeg, speedKmh, speedLimitKmh, nearbyWays)
            }

            if (packet != null) {
                _lastPacket.value = packet
                val compactJson = packet.toCompactJson(maxBytes = 960)
                _lastPacketJson.value = compactJson
                wearBridge.sendJsonPayload(compactJson)
                updateNotification(
                    "${packet.distanceToTurnMeters} m · ${packet.streetName} (${packet.speedKmh}/${packet.speedLimitKmh} km/h)"
                )
            }
        }
    }

    private suspend fun buildOsmRoutePacket(
        userGeo: GeoPointD,
        headingDeg: Double,
        speedKmh: Int,
        speedLimitKmh: Int,
        nearbyWays: List<OsmRoadWay>
    ): WatchNavPacket? {
        val route = activeOsmRoute ?: return null
        if (route.steps.isEmpty()) return null

        // Deteksi keluar jalur (Auto Off-Route Detection > 45 m selama 3 tick berturut-turut)
        val distFromRoute = VectorProjector.minDistanceToPolylineMeters(userGeo, route.geometry)
        if (distFromRoute > OFF_ROUTE_THRESHOLD_METERS && !isReroutingNow) {
            offRouteCount++
            if (offRouteCount >= 3 && activeDestination != null) {
                triggerAutoReroute(userGeo, activeDestination!!)
            }
        } else if (distFromRoute <= OFF_ROUTE_THRESHOLD_METERS) {
            offRouteCount = 0
        }

        // Majukan step jika sudah melewati titik manuver (< 22 meter)
        while (currentStepIdx < route.steps.lastIndex) {
            val distToCurr = VectorProjector.haversineMeters(userGeo, route.steps[currentStepIdx].location)
            if (distToCurr < 22.0) {
                currentStepIdx++
                lastVibStage = 0
            } else {
                break
            }
        }

        val step = route.steps[currentStepIdx]
        val nextStep = route.steps.getOrNull(currentStepIdx + 1)
        val distToTurn = VectorProjector.haversineMeters(userGeo, step.location).roundToInt()
        val remainingMeters = (distToTurn + route.steps.drop(currentStepIdx + 1).sumOf { it.distanceMeters }).roundToInt()
        val remainingSec = route.steps.drop(currentStepIdx).sumOf { it.durationSeconds }
        val etaMin = (remainingSec / 60.0).roundToInt().coerceAtLeast(1)
        val arrivalClock = formatArrivalClock(etaMin)

        // TTS Bahasa Indonesia untuk belokan & peringatan batas kecepatan
        voiceGuidance.announceTurnIfNeeded(currentStepIdx, step.maneuver, distToTurn, step.streetName)
        val isOverspeed = speedKmh > speedLimitKmh + 3
        if (isOverspeed) {
            voiceGuidance.announceOverspeed(speedLimitKmh)
        }

        val vibLevel = when {
            isReroutingNow -> 2
            isOverspeed -> 2
            else -> computeVibrationCue(distToTurn)
        }

        val metersPerPixel = when {
            speedKmh > 55 -> 1.35
            distToTurn < 120 -> 0.65
            else -> 0.90
        }

        val projected = VectorProjector.projectFrame(
            userPos = userGeo,
            headingDeg = headingDeg,
            routeGeo = route.geometry,
            nearbyRoadsGeo = nearbyWays.map { it.points },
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
            nextManeuver = nextStep?.maneuver,
            nextDistanceMeters = nextStep?.distanceMeters?.roundToInt(),
            vehicleCursor = selectedVehicle,
            isRerouting = isReroutingNow,
            vibrationLevel = vibLevel,
            routeScreenCoords = projected.routeCoords,
            roadScreenPolylines = projected.roadPolylines,
            turnScreenPoint = projected.turnPoint
        )
    }

    private fun triggerAutoReroute(currentPos: GeoPointD, destination: GeoPointD) {
        isReroutingNow = true
        offRouteCount = 0
        voiceGuidance.announceRerouting()
        serviceScope.launch {
            val freshRoute = osrmRouter.fetchRoute(currentPos, destination, "driving")
            if (freshRoute != null) {
                activeOsmRoute = freshRoute
                currentStepIdx = 0
                lastVibStage = 0
            }
            isReroutingNow = false
        }
    }

    private fun buildGmapsMirrorPacket(
        userGeo: GeoPointD,
        headingDeg: Double,
        speedKmh: Int,
        speedLimitKmh: Int,
        nearbyWays: List<OsmRoadWay>
    ): WatchNavPacket {
        val gmaps = GoogleMapsNotificationListener.liveNavState.value
        val distToTurn = gmaps?.distanceToTurnMeters ?: 0
        val maneuver = gmaps?.maneuver ?: ManeuverCode.STRAIGHT
        val street = gmaps?.streetName ?: "Buka Google Maps & Mulai Rute"
        val rem = gmaps?.remainingMeters ?: 0
        val eta = gmaps?.etaMinutes ?: 1
        val arrivalClock = formatArrivalClock(eta)
        val isOverspeed = speedKmh > speedLimitKmh + 3

        val vibLevel = when {
            isOverspeed -> 2
            gmaps != null -> computeVibrationCue(distToTurn)
            else -> 0
        }

        val projected = VectorProjector.projectFrame(
            userPos = userGeo,
            headingDeg = headingDeg,
            routeGeo = emptyList(),
            nearbyRoadsGeo = nearbyWays.map { it.points },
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
            vehicleCursor = selectedVehicle,
            isRerouting = false,
            vibrationLevel = vibLevel,
            routeScreenCoords = syntheticRoute,
            roadScreenPolylines = projected.roadPolylines,
            turnScreenPoint = syntheticTurnPt
        )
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

    private fun computeVibrationCue(distMeters: Int): Int {
        return when {
            distMeters <= 30 && lastVibStage < 2 -> {
                lastVibStage = 2
                2
            }
            distMeters in 31..110 && lastVibStage < 1 -> {
                lastVibStage = 1
                1
            }
            distMeters > 160 -> {
                lastVibStage = 0
                0
            }
            else -> 0
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        runCatching { locationManager.removeUpdates(this) }
        wearBridge.sendIdle(activeSource.wireValue)
        wearBridge.release()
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
            .setContentTitle("FitNav Pro → Watch Fit 5 Pro")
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
