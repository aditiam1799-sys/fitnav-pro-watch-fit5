package com.fitnav.pro

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fitnav.pro.cache.OfflineRouteCache
import com.fitnav.pro.gmaps.GoogleMapsNotificationListener
import com.fitnav.pro.maps.GoogleMapsLinkResolver
import com.fitnav.pro.maps.NominatimGeocoder
import com.fitnav.pro.maps.OsrmRouter
import com.fitnav.pro.maps.QuickPoiFinder
import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.NavSource
import com.fitnav.pro.model.QuickPoiCategory
import com.fitnav.pro.model.RoutingProfile
import com.fitnav.pro.model.SearchPlace
import com.fitnav.pro.model.ThemeSchedule
import com.fitnav.pro.model.VehicleCursor
import com.fitnav.pro.model.WatchDisplayMode
import com.fitnav.pro.service.NavigationForegroundService
import com.fitnav.pro.wear.WearEngineBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline

class MainActivity : ComponentActivity() {

    private lateinit var wearBridge: WearEngineBridge
    private val sharedIntentText = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        wearBridge = WearEngineBridge(
            context = this,
            onStopRequestedFromWatch = { NavigationForegroundService.stop(this) },
            onMuteToggledFromWatch = { muted -> NavigationForegroundService.voiceEnabled = !muted }
        )
        handleIncomingIntent(intent)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    FitNavCompanionScreen(
                        wearBridge = wearBridge,
                        incomingSharedFlow = sharedIntentText
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let { sharedIntentText.value = it }
            }
            Intent.ACTION_VIEW -> {
                intent.dataString?.let { sharedIntentText.value = it }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        wearBridge.release()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FitNavCompanionScreen(
    wearBridge: WearEngineBridge,
    incomingSharedFlow: MutableStateFlow<String?>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val wearState by wearBridge.state.collectAsState()
    val watchMode by wearBridge.watchMode.collectAsState()
    val isNavigating by NavigationForegroundService.isRunning.collectAsState()
    val lastPacket by NavigationForegroundService.lastPacket.collectAsState()
    val lastPacketJson by NavigationForegroundService.lastPacketJson.collectAsState()
    val lastSummary by NavigationForegroundService.lastTripSummary.collectAsState()
    val gmapsLive by GoogleMapsNotificationListener.liveNavState.collectAsState()
    val sharedPayload by incomingSharedFlow.collectAsState()

    var selectedSource by remember { mutableStateOf(NavSource.OSM) }
    var routingProfile by remember { mutableStateOf(RoutingProfile.MOTORCYCLE_NO_TOLL) }
    var selectedVehicle by remember { mutableStateOf(VehicleCursor.MOTORCYCLE) }
    var themeSchedule by remember { mutableStateOf(ThemeSchedule.AUTO) }
    var voiceEnabled by remember { mutableStateOf(true) }

    var searchQuery by remember { mutableStateOf("Malioboro Yogyakarta") }
    var searchResults by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var stops by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var activeRoute by remember { mutableStateOf<NavRoute?>(null) }
    var statusNote by remember { mutableStateOf("Pilih tujuan, bagikan dari Google Maps, atau cari POI terdekat") }

    val geocoder = remember { NominatimGeocoder() }
    val router = remember { OsrmRouter() }
    val poiFinder = remember { QuickPoiFinder() }
    val linkResolver = remember { GoogleMapsLinkResolver() }
    val offlineCache = remember { OfflineRouteCache(context) }

    fun recomputeRoute(targetStops: List<SearchPlace>, profile: RoutingProfile = routingProfile) {
        if (targetStops.isEmpty()) {
            activeRoute = null
            return
        }
        scope.launch {
            statusNote = "Menghitung rute ${profile.label} (${targetStops.size} tujuan)..."
            val origin = NavigationForegroundService.lastLocation.value ?: GeoPointD(-7.7926, 110.3658)
            val allPoints = listOf(origin) + targetStops.map { it.point }
            val route = router.fetchMultiStopRoute(allPoints, profile)
            if (route != null) {
                activeRoute = route
                offlineCache.saveRoute(route)
                val km = String.format("%.1f", route.totalDistanceMeters / 1000.0)
                val min = (route.totalDurationSeconds / 60.0).toInt().coerceAtLeast(1)
                statusNote = "Rute siap (${profile.label}): $km km · $min mnt"
            } else {
                statusNote = "Gagal menghitung rute OSRM (cek koneksi internet)"
            }
        }
    }

    // Tangkap Share langsung dari Google Maps ("Share -> FitNav Pro")
    LaunchedEffect(sharedPayload) {
        val raw = sharedPayload ?: return@LaunchedEffect
        incomingSharedFlow.value = null
        statusNote = "Mengurai tautan Google Maps yang dibagikan..."
        val resolved = linkResolver.resolveSharedText(raw)
        if (resolved != null) {
            selectedSource = NavSource.OSM
            stops = (stops + resolved).takeLast(5)
            recomputeRoute(stops)
        } else {
            statusNote = "Tautan lokasi tidak dapat diurai: $raw"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("FitNav Pro v3", fontWeight = FontWeight.Bold)
                        Text(
                            "Watch Fit 5 Pro · GNavi + EZ Maps + ETLE + Lane Guidance",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Live HUD ala GNavi (Belokan sekarang + Berikutnya + Lane + ETLE)
            if (isNavigating && lastPacket != null) {
                val p = lastPacket!!
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${p.distanceToTurnMeters} m · ${p.maneuver.spokenId.replaceFirstChar { it.uppercase() }} ke ${p.streetName}",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (p.nextManeuver != null && p.nextDistanceMeters != null) {
                            Text("Berikutnya: ${p.nextDistanceMeters} m · ${p.nextManeuver.spokenId}", style = MaterialTheme.typography.bodySmall)
                        }
                        if (p.laneGuidance != null) {
                            Text("Lajur disarankan: ${p.laneGuidance}", style = MaterialTheme.typography.labelMedium)
                        }
                        if (p.etleCameraAhead != null) {
                            Text(
                                "PERINGATAN ETLE: ${p.etleCameraAhead.first} m di depan (Batas ${p.etleCameraAhead.second} km/h)",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        Text(
                            "Tiba ${p.arrivalClock} (${p.etaMinutes} mnt · ${p.remainingMeters} m) · ${p.speedKmh}/${p.speedLimitKmh} km/h",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // 2. Ringkasan Perjalanan Terakhir (jika baru selesai)
            if (!isNavigating && lastSummary != null) {
                val s = lastSummary!!
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Ringkasan Perjalanan Terakhir", fontWeight = FontWeight.Bold)
                        Text(
                            "Jarak ${String.format("%.1f", s.distanceMeters / 1000.0)} km · ${s.durationMinutes} mnt · " +
                                "Rata-rata ${s.avgSpeedKmh} km/h · Maks ${s.maxSpeedKmh} km/h",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // 3. Koneksi Huawei Wear Engine
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Koneksi Jam (Wear Engine)", fontWeight = FontWeight.SemiBold)
                    Text(wearState.statusMessage, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { wearBridge.requestAuthAndConnect() }) { Text("Hubungkan Jam") }
                        OutlinedButton(onClick = { wearBridge.pingWatchApp() }) { Text("Ping Jam") }
                    }
                }
            }

            // 4. Tampilan Jam (5 Mode), Tema Siang/Malam, Ikon Kendaraan, & Suara TTS
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tampilan Layar Watch Fit 5 Pro (5 Mode)", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WatchDisplayMode.entries.forEach { mode ->
                            FilterChip(
                                selected = watchMode == mode,
                                onClick = {
                                    wearBridge.sendDisplayConfig(
                                        mode = mode,
                                        vehicleCursor = selectedVehicle,
                                        isNight = NavigationForegroundService.resolveNightTheme(themeSchedule)
                                    )
                                },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text(watchMode.desc, style = MaterialTheme.typography.bodySmall)

                    Text("Tema Siang / Malam GNavi", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ThemeSchedule.entries.forEach { sch ->
                            FilterChip(
                                selected = themeSchedule == sch,
                                onClick = {
                                    themeSchedule = sch
                                    NavigationForegroundService.themeSchedule = sch
                                    wearBridge.sendDisplayConfig(
                                        mode = watchMode,
                                        vehicleCursor = selectedVehicle,
                                        isNight = NavigationForegroundService.resolveNightTheme(sch)
                                    )
                                },
                                label = { Text(sch.label) }
                            )
                        }
                    }

                    Text("Ikon Kendaraan & Profil Rute", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VehicleCursor.entries.forEach { veh ->
                            FilterChip(
                                selected = selectedVehicle == veh,
                                onClick = {
                                    selectedVehicle = veh
                                    NavigationForegroundService.selectedVehicle = veh
                                    wearBridge.sendDisplayConfig(
                                        mode = watchMode,
                                        vehicleCursor = veh,
                                        isNight = NavigationForegroundService.resolveNightTheme(themeSchedule)
                                    )
                                },
                                label = { Text(veh.label) }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RoutingProfile.entries.forEach { prof ->
                            FilterChip(
                                selected = routingProfile == prof,
                                onClick = {
                                    routingProfile = prof
                                    if (stops.isNotEmpty()) recomputeRoute(stops, prof)
                                },
                                label = { Text(prof.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Panduan Suara (TTS Indonesia)", fontWeight = FontWeight.SemiBold)
                            Text("Belokan, ETLE, overspeed & auto re-route", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = voiceEnabled,
                            onCheckedChange = {
                                voiceEnabled = it
                                NavigationForegroundService.voiceEnabled = it
                            }
                        )
                    }
                }
            }

            // 5. Sumber Navigasi (Hybrid)
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sumber Navigasi (Hybrid)", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NavSource.entries.forEach { src ->
                            FilterChip(
                                selected = selectedSource == src,
                                onClick = { selectedSource = src },
                                label = { Text(src.label) }
                            )
                        }
                    }
                }
            }

            // 6A. Mode OSM Mandiri: Quick-POI + Multi-Stop + Cache Offline
            if (selectedSource == NavSource.OSM) {
                Card {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Cari Cepat 1-Ketuk (POI Terdekat)", fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            QuickPoiCategory.entries.forEach { cat ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        scope.launch {
                                            statusNote = "Mencari ${cat.label} terdekat..."
                                            val pos = NavigationForegroundService.lastLocation.value ?: GeoPointD(-7.7926, 110.3658)
                                            searchResults = poiFinder.findNearby(pos, cat)
                                            statusNote = if (searchResults.isEmpty()) {
                                                "${cat.label} tidak ditemukan dalam radius 3 km"
                                            } else {
                                                "Ketuk hasil ${cat.label} untuk menambah ke rute"
                                            }
                                        }
                                    },
                                    label = { Text(cat.label) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Cari alamat / Share dari Google Maps") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        statusNote = "Mencari di OpenStreetMap..."
                                        searchResults = geocoder.search(searchQuery)
                                        statusNote = if (searchResults.isEmpty()) "Tidak ditemukan" else "Pilih tujuan (+ maks 5 stop)"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Cari Tujuan") }
                            OutlinedButton(
                                onClick = {
                                    val cached = offlineCache.loadLastRoute()
                                    if (cached != null) {
                                        activeRoute = cached
                                        statusNote = "Rute offline terakhir dimuat (${String.format("%.1f", cached.totalDistanceMeters / 1000.0)} km)"
                                    } else {
                                        statusNote = "Belum ada rute tersimpan di cache offline"
                                    }
                                }
                            ) { Text("Cache Offline") }
                        }

                        searchResults.forEach { place ->
                            OutlinedButton(
                                onClick = {
                                    if (stops.size < 5) {
                                        stops = stops + place
                                        recomputeRoute(stops)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("+ ${place.shortName}", maxLines = 1)
                            }
                        }

                        if (stops.isNotEmpty()) {
                            Text("Titik Singgah & Tujuan (${stops.size}/5):", fontWeight = FontWeight.SemiBold)
                            stops.forEachIndexed { idx, st ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${idx + 1}. ${st.shortName}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    OutlinedButton(onClick = {
                                        stops = stops.filterIndexed { i, _ -> i != idx }
                                        recomputeRoute(stops)
                                    }) { Text("Hapus") }
                                }
                            }
                        }

                        OsmRoutePreviewMap(
                            route = activeRoute,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        )
                    }
                }
            } else {
                // 6B. Mode Mirror Google Maps
                Card {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Google Maps Mirror + ETLE & GPS Mini-Map", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Aktifkan Akses Notifikasi untuk FitNav Pro, lalu mulai navigasi di Google Maps — atau gunakan tombol 'Bagikan -> FitNav Pro' di Google Maps agar rute OSM penuh & lane guidance langsung aktif!",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Buka Pengaturan Akses Notifikasi") }
                        if (gmapsLive != null) {
                            Text(
                                "Live Google Maps: ${gmapsLive!!.distanceToTurnMeters} m · ${gmapsLive!!.streetName} (${gmapsLive!!.maneuver.code})",
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text("Menunggu notifikasi navigasi aktif dari Google Maps...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // 7. Tombol Mulai / Hentikan Streaming
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        NavigationForegroundService.start(
                            context = context,
                            source = selectedSource,
                            osmRoute = activeRoute,
                            waypoints = stops.map { it.point },
                            profile = routingProfile,
                            vehicle = selectedVehicle,
                            schedule = themeSchedule,
                            voiceOn = voiceEnabled
                        )
                        statusNote = "Streaming navigasi v3 Pro aktif ke Watch Fit 5 Pro"
                    },
                    enabled = !isNavigating && (selectedSource == NavSource.GMAPS || activeRoute != null),
                    modifier = Modifier.weight(1f)
                ) { Text("Mulai Navigasi") }
                OutlinedButton(
                    onClick = {
                        NavigationForegroundService.stop(context)
                        statusNote = "Navigasi dihentikan"
                    },
                    enabled = isNavigating,
                    modifier = Modifier.weight(1f)
                ) { Text("Hentikan") }
            }

            Text(statusNote, style = MaterialTheme.typography.bodySmall)

            if (lastPacketJson != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "Paket Wear Engine v3 (${wearState.lastPacketBytes} / 1024 byte)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(lastPacketJson!!, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun OsmRoutePreviewMap(route: NavRoute?, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(15.5)
                controller.setCenter(GeoPoint(-7.7926, 110.3658))
            }
        },
        update = { mapView ->
            mapView.overlays.clear()
            if (route != null && route.geometry.isNotEmpty()) {
                val poly = Polyline().apply {
                    setPoints(route.geometry.map { GeoPoint(it.lat, it.lon) })
                }
                mapView.overlays.add(poly)
                val first = route.geometry.first()
                mapView.controller.setCenter(GeoPoint(first.lat, first.lon))
            }
            mapView.invalidate()
        }
    )
}
