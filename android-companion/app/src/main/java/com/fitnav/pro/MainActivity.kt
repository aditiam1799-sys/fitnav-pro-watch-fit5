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
import com.fitnav.pro.gmaps.GoogleMapsNotificationListener
import com.fitnav.pro.maps.NominatimGeocoder
import com.fitnav.pro.maps.OsrmRouter
import com.fitnav.pro.model.GeoPointD
import com.fitnav.pro.model.NavRoute
import com.fitnav.pro.model.NavSource
import com.fitnav.pro.model.SearchPlace
import com.fitnav.pro.model.VehicleCursor
import com.fitnav.pro.model.WatchDisplayMode
import com.fitnav.pro.service.NavigationForegroundService
import com.fitnav.pro.wear.WearEngineBridge
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline

class MainActivity : ComponentActivity() {

    private lateinit var wearBridge: WearEngineBridge

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        wearBridge = WearEngineBridge(
            context = this,
            onStopRequestedFromWatch = { NavigationForegroundService.stop(this) }
        )

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    FitNavCompanionScreen(wearBridge = wearBridge)
                }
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
fun FitNavCompanionScreen(wearBridge: WearEngineBridge) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val wearState by wearBridge.state.collectAsState()
    val watchMode by wearBridge.watchMode.collectAsState()
    val isNavigating by NavigationForegroundService.isRunning.collectAsState()
    val lastPacket by NavigationForegroundService.lastPacket.collectAsState()
    val lastPacketJson by NavigationForegroundService.lastPacketJson.collectAsState()
    val gmapsLive by GoogleMapsNotificationListener.liveNavState.collectAsState()

    var selectedSource by remember { mutableStateOf(NavSource.OSM) }
    var selectedVehicle by remember { mutableStateOf(VehicleCursor.CAR) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("Malioboro Yogyakarta") }
    var searchResults by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var selectedPlace by remember { mutableStateOf<SearchPlace?>(null) }
    var activeRoute by remember { mutableStateOf<NavRoute?>(null) }
    var statusNote by remember { mutableStateOf("Pilih tujuan OSM atau aktifkan Mirror Google Maps") }

    val geocoder = remember { NominatimGeocoder() }
    val router = remember { OsrmRouter() }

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
                        Text("FitNav Pro", fontWeight = FontWeight.Bold)
                        Text(
                            "Watch Fit 5 Pro · GNavi + EZ Maps Hybrid",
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
            // 1. Live HUD ala GNavi (muncul saat navigasi aktif: belokan sekarang + berikutnya + batas kecepatan)
            if (isNavigating && lastPacket != null) {
                val p = lastPacket!!
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${p.distanceToTurnMeters} m · ${p.maneuver.spokenId.replaceFirstChar { it.uppercase() }} ke ${p.streetName}",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (p.nextManeuver != null && p.nextDistanceMeters != null) {
                            Text(
                                "Berikutnya: ${p.nextDistanceMeters} m · ${p.nextManeuver.spokenId}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            "Tiba ${p.arrivalClock} (${p.etaMinutes} mnt · ${p.remainingMeters} m) · Kecepatan ${p.speedKmh}/${p.speedLimitKmh} km/h",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // 2. Status Koneksi Huawei Wear Engine
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Koneksi Jam (Wear Engine)", fontWeight = FontWeight.SemiBold)
                    Text(wearState.statusMessage, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { wearBridge.requestAuthAndConnect() }) {
                            Text("Hubungkan Jam")
                        }
                        OutlinedButton(onClick = { wearBridge.pingWatchApp() }) {
                            Text("Ping Jam")
                        }
                    }
                }
            }

            // 3. Pengaturan Tampilan Jam (4 Mode), Ikon Kendaraan, & Panduan Suara TTS
            Card {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tampilan Layar Watch Fit 5 Pro (408×480)", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WatchDisplayMode.entries.forEach { mode ->
                            FilterChip(
                                selected = watchMode == mode,
                                onClick = { wearBridge.sendDisplayConfig(mode, selectedVehicle) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text(watchMode.desc, style = MaterialTheme.typography.bodySmall)

                    Text("Ikon Kendaraan di Peta", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VehicleCursor.entries.forEach { veh ->
                            FilterChip(
                                selected = selectedVehicle == veh,
                                onClick = {
                                    selectedVehicle = veh
                                    NavigationForegroundService.selectedVehicle = veh
                                    wearBridge.sendDisplayConfig(watchMode, veh)
                                },
                                label = { Text(veh.label) }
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
                            Text(
                                "Suara belokan, auto re-route & peringatan batas kecepatan",
                                style = MaterialTheme.typography.bodySmall
                            )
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

            // 4. Sumber Navigasi (Hybrid)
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

            // 5A. Panel Mode OSM Mandiri
            if (selectedSource == NavSource.OSM) {
                Card {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Peta & Rute OpenStreetMap", fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Cari tujuan (mis. Malioboro, Stasiun Gambir)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    statusNote = "Mencari lokasi di OpenStreetMap..."
                                    searchResults = geocoder.search(searchQuery)
                                    statusNote = if (searchResults.isEmpty()) {
                                        "Lokasi tidak ditemukan"
                                    } else {
                                        "Pilih salah satu hasil di bawah"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cari Tujuan")
                        }

                        searchResults.forEach { place ->
                            OutlinedButton(
                                onClick = {
                                    selectedPlace = place
                                    scope.launch {
                                        statusNote = "Menghitung rute OSRM..."
                                        val origin = NavigationForegroundService.lastLocation.value
                                            ?: GeoPointD(-7.7926, 110.3658)
                                        activeRoute = router.fetchRoute(origin, place.point, "driving")
                                        statusNote = if (activeRoute != null) {
                                            val km = String.format("%.1f", activeRoute!!.totalDistanceMeters / 1000.0)
                                            val min = (activeRoute!!.totalDurationSeconds / 60.0).toInt().coerceAtLeast(1)
                                            "Rute siap ke ${place.shortName}: $km km · $min mnt"
                                        } else {
                                            "Gagal mengambil rute OSRM"
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(place.shortName, maxLines = 1)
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
                // 5B. Panel Mode Mirror Google Maps
                Card {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Google Maps Mirror + GPS Mini-Map", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Aktifkan Akses Notifikasi untuk FitNav Pro, lalu mulai navigasi di Google Maps. " +
                                "Panah, jarak, nama jalan, rambu batas kecepatan OSM, dan mini-map akan tampil otomatis di Watch Fit 5 Pro.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Buka Pengaturan Akses Notifikasi")
                        }
                        if (gmapsLive != null) {
                            Text(
                                "Live Google Maps: ${gmapsLive!!.distanceToTurnMeters} m · ${gmapsLive!!.streetName} (${gmapsLive!!.maneuver.code})",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text(
                                "Menunggu notifikasi navigasi aktif dari Google Maps...",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            // 6. Tombol Mulai / Hentikan Streaming ke Jam
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        NavigationForegroundService.start(
                            context = context,
                            source = selectedSource,
                            osmRoute = activeRoute,
                            destination = selectedPlace?.point,
                            vehicle = selectedVehicle,
                            voiceOn = voiceEnabled
                        )
                        statusNote = "Streaming navigasi aktif ke Watch Fit 5 Pro"
                    },
                    enabled = !isNavigating && (selectedSource == NavSource.GMAPS || activeRoute != null),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Mulai Navigasi")
                }
                OutlinedButton(
                    onClick = {
                        NavigationForegroundService.stop(context)
                        statusNote = "Navigasi dihentikan"
                    },
                    enabled = isNavigating,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Hentikan")
                }
            }

            Text(statusNote, style = MaterialTheme.typography.bodySmall)

            if (lastPacketJson != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "Paket Wear Engine Terakhir (${wearState.lastPacketBytes} / 1024 byte)",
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
