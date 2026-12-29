package com.fitnav.pro

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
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
import com.fitnav.pro.model.TripSummary
import com.fitnav.pro.model.VehicleCursor
import com.fitnav.pro.model.WatchDisplayMode
import com.fitnav.pro.model.WatchNavPacket
import com.fitnav.pro.service.NavigationForegroundService
import com.fitnav.pro.wear.WearEngineBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline

private val FitNavDarkColors = darkColorScheme(
    primary = Color(0xFF1E5EFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF13264A),
    onPrimaryContainer = Color(0xFFE0ECFF),
    secondary = Color(0xFF12B86A),
    onSecondary = Color(0xFF061A10),
    background = Color(0xFF0A0D12),
    onBackground = Color(0xFFF3F6FA),
    surface = Color(0xFF121720),
    onSurface = Color(0xFFF3F6FA),
    surfaceVariant = Color(0xFF1A2230),
    onSurfaceVariant = Color(0xFF9BA9BE),
    outline = Color(0xFF263244),
    error = Color(0xFFD92D20),
    onError = Color(0xFFFFFFFF)
)

private val FitNavLightColors = lightColorScheme(
    primary = Color(0xFF1A56DB),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3EDFF),
    onPrimaryContainer = Color(0xFF0E234D),
    secondary = Color(0xFF0E9F5C),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF0E1522),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1522),
    surfaceVariant = Color(0xFFE9EEF5),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD0DAE6),
    error = Color(0xFFC81E1E),
    onError = Color(0xFFFFFFFF)
)

private val SignalAmber = Color(0xFFFFB020)
private val SignalEmerald = Color(0xFF12B86A)

class MainActivity : ComponentActivity() {

    private lateinit var wearBridge: WearEngineBridge
    private val sharedIntentText = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        wearBridge = WearEngineBridge.getInstance(applicationContext)
        handleIncomingIntent(intent)

        setContent {
            var useDarkTheme by remember { mutableStateOf(true) }
            MaterialTheme(colorScheme = if (useDarkTheme) FitNavDarkColors else FitNavLightColors) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FitNavCompanionScreen(
                        wearBridge = wearBridge,
                        incomingSharedFlow = sharedIntentText,
                        useDarkTheme = useDarkTheme,
                        onToggleTheme = { useDarkTheme = !useDarkTheme }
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
        // Shared WearEngineBridge singleton remains alive while NavigationForegroundService runs.
    }
}

private val FALLBACK_ORIGIN_YOGYA = GeoPointD(-7.7926, 110.3658)

private fun resolveBestOrigin(context: Context): Pair<GeoPointD, Boolean> {
    NavigationForegroundService.lastLocation.value?.let { return it to false }

    val hasFine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    if (hasFine || hasCoarse) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        val freshest = providers.mapNotNull { provider ->
            runCatching { lm?.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (freshest != null) {
            return GeoPointD(freshest.latitude, freshest.longitude) to false
        }
    }

    return FALLBACK_ORIGIN_YOGYA to true
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FitNavCompanionScreen(
    wearBridge: WearEngineBridge,
    incomingSharedFlow: MutableStateFlow<String?>,
    useDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val wearState by wearBridge.state.collectAsState()
    val watchMode by wearBridge.watchMode.collectAsState()
    val isVoiceMuted by wearBridge.isVoiceMuted.collectAsState()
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
    val voiceEnabled = !isVoiceMuted

    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var stops by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    var activeRoute by remember { mutableStateOf<NavRoute?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var showTelemetry by remember { mutableStateOf(false) }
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
            isBusy = true
            try {
                statusNote = "Menghitung rute ${profile.label} (${targetStops.size} tujuan)..."
                val (origin, usedFallback) = resolveBestOrigin(context)
                val allPoints = listOf(origin) + targetStops.map { it.point }
                val route = router.fetchMultiStopRoute(allPoints, profile)
                if (route != null) {
                    activeRoute = route
                    offlineCache.saveRoute(route)
                    val km = String.format("%.1f", route.totalDistanceMeters / 1000.0)
                    val min = (route.totalDurationSeconds / 60.0).toInt().coerceAtLeast(1)
                    val fallbackNote = buildString {
                        if (usedFallback) append(" · GPS belum terkunci (pakai titik demo)")
                        if (profile.excludeMotorway && !route.tollExclusionApplied) {
                            append(" · Server OSRM tidak mendukung filter hindari tol")
                        }
                    }
                    statusNote = "Rute siap (${profile.label}): $km km · $min mnt$fallbackNote"
                } else {
                    statusNote = "Gagal menghitung rute OSRM (cek koneksi internet)"
                }
            } finally {
                isBusy = false
            }
        }
    }

    LaunchedEffect(sharedPayload) {
        val raw = sharedPayload ?: return@LaunchedEffect
        incomingSharedFlow.value = null
        isBusy = true
        try {
            statusNote = "Mengurai tautan Google Maps yang dibagikan..."
            val resolved = linkResolver.resolveSharedText(raw)
            if (resolved != null) {
                selectedSource = NavSource.OSM
                stops = (stops + resolved).takeLast(5)
                recomputeRoute(stops)
            } else {
                statusNote = "Tautan lokasi tidak dapat diurai: $raw"
            }
        } finally {
            isBusy = false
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

    val cs = MaterialTheme.colorScheme
    val isWatchConnected = wearState.connectedDeviceName != null

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = cs.background,
                    titleContentColor = cs.onBackground
                ),
                title = {
                    Column {
                        Text(
                            text = "FitNav Pro v3",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            letterSpacing = (-0.4).sp
                        )
                        Text(
                            text = "Huawei Watch Fit 5 Pro",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = onToggleTheme,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, cs.outline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .heightIn(min = 44.dp)
                    ) {
                        Text(
                            text = if (useDarkTheme) "Mode Terang" else "Mode Gelap",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onBackground
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Live Watch Connection Strip
            InstrumentPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (isWatchConnected) SignalEmerald else cs.onSurfaceVariant)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = wearState.connectedDeviceName ?: "Watch Fit 5 Pro",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onSurface
                            )
                            Text(
                                text = wearState.statusMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { wearBridge.requestAuthAndConnect() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Text("Hubungkan Jam")
                    }
                    OutlinedButton(
                        onClick = { wearBridge.pingWatchApp() },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, cs.outline),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Ping Jam", color = cs.onSurface)
                    }
                }
            }

            // 2. Active Navigation Live HUD OR Trip Summary 2x2 Grid
            if (isNavigating && lastPacket != null) {
                ActiveNavHudBanner(packet = lastPacket!!)
            } else if (!isNavigating && lastSummary != null) {
                TripSummaryPanel(summary = lastSummary!!)
            }

            // 3. Primary Route & Map Workspace
            InstrumentPanel {
                Text(
                    text = "Rute dan Sumber Navigasi",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Segmented source switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceVariant)
                        .border(1.dp, cs.outline, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    NavSource.entries.forEach { src ->
                        val selected = selectedSource == src
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) cs.surface else Color.Transparent)
                                .clickable { selectedSource = src }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = src.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) cs.onSurface else cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (selectedSource == NavSource.OSM) {
                    OsmRoutePreviewMap(
                        route = activeRoute,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.dp, cs.outline, RoundedCornerShape(14.dp))
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Cari alamat atau tujuan") },
                        placeholder = { Text("Contoh: Stasiun Gambir Jakarta") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !isBusy && searchQuery.trim().length >= 2,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    try {
                                        statusNote = "Mencari di OpenStreetMap..."
                                        searchResults = geocoder.search(searchQuery)
                                        statusNote = if (searchResults.isEmpty()) {
                                            "Alamat tidak ditemukan, coba kata kunci lain"
                                        } else {
                                            "Ketuk hasil untuk menambah tujuan (maks 5 titik)"
                                        }
                                    } finally {
                                        isBusy = false
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                        ) {
                            Text(if (isBusy) "Memuat..." else "Cari Tujuan")
                        }
                        OutlinedButton(
                            enabled = !isBusy,
                            onClick = {
                                val cached = offlineCache.loadLastRoute()
                                if (cached != null) {
                                    activeRoute = cached
                                    statusNote = "Rute offline dimuat (${String.format("%.1f", cached.totalDistanceMeters / 1000.0)} km)"
                                } else {
                                    statusNote = "Belum ada rute tersimpan di cache offline"
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, cs.outline),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Cache Offline", color = cs.onSurface)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Cari POI Terdekat",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(QuickPoiCategory.entries) { cat ->
                            FilterChip(
                                selected = false,
                                enabled = !isBusy,
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        try {
                                            statusNote = "Mencari ${cat.label} terdekat..."
                                            val (pos, usedFallback) = resolveBestOrigin(context)
                                            searchResults = poiFinder.findNearby(pos, cat)
                                            val gpsHint = if (usedFallback) " (GPS belum terkunci)" else ""
                                            statusNote = if (searchResults.isEmpty()) {
                                                "${cat.label} tidak ditemukan dalam radius 3 km$gpsHint"
                                            } else {
                                                "Ketuk hasil ${cat.label} untuk menambah ke rute$gpsHint"
                                            }
                                        } finally {
                                            isBusy = false
                                        }
                                    }
                                },
                                label = { Text(cat.label) }
                            )
                        }
                    }

                    if (searchResults.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            searchResults.forEach { place ->
                                OutlinedButton(
                                    onClick = {
                                        if (stops.size < 5) {
                                            stops = stops + place
                                            searchResults = emptyList()
                                            recomputeRoute(stops)
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, cs.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                ) {
                                    Text(
                                        text = "+ ${place.shortName}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = cs.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = cs.outline)
                    Spacer(modifier = Modifier.height(10.dp))

                    if (stops.isEmpty()) {
                        Text(
                            text = "Belum ada tujuan dipilih. Cari alamat, pilih POI terdekat, atau bagikan lokasi dari Google Maps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    } else {
                        Text(
                            text = "Daftar Tujuan (${stops.size}/5)",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.labelLarge,
                            color = cs.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            stops.forEachIndexed { idx, st ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cs.surfaceVariant)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${st.shortName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            stops = stops.filterIndexed { i, _ -> i != idx }
                                            recomputeRoute(stops)
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Text("Hapus", color = cs.error)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Aktifkan Akses Notifikasi untuk FitNav Pro, lalu mulai rute di Google Maps. Anda juga bisa memakai tombol Bagikan ke FitNav Pro dari Google Maps untuk mendapatkan peta vektor penuh dan penunjuk lajur.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, cs.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Buka Pengaturan Akses Notifikasi", color = cs.onSurface)
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.surfaceVariant)
                            .border(1.dp, cs.outline, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        if (gmapsLive != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${gmapsLive!!.distanceToTurnMeters} m · ${gmapsLive!!.maneuver.spokenId.replaceFirstChar { it.uppercase() }}",
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface
                                )
                                Text(
                                    text = "${gmapsLive!!.streetName} · ETA ${gmapsLive!!.etaMinutes} mnt",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = "Menunggu notifikasi navigasi aktif dari Google Maps...",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 4. Primary Navigation Action Bar
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                            statusNote = "Navigasi aktif dan streaming ke Watch Fit 5 Pro"
                        },
                        enabled = !isNavigating && !isBusy && (selectedSource == NavSource.GMAPS || activeRoute != null),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                    ) {
                        Text("Mulai Navigasi ke Jam", fontWeight = FontWeight.Bold)
                    }
                    if (isNavigating) {
                        Button(
                            onClick = {
                                NavigationForegroundService.stop(context)
                                statusNote = "Navigasi dihentikan"
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.error,
                                contentColor = cs.onError
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("Hentikan", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(
                    text = statusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }

            // 5. Watch Display Studio & Riding Preferences
            InstrumentPanel {
                Text(
                    text = "Tampilan Watch Fit 5 Pro",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = cs.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary,
                                selectedLabelColor = cs.onPrimary
                            ),
                            label = { Text(mode.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = watchMode.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = cs.outline)
                Spacer(modifier = Modifier.height(12.dp))

                Text("Tema Siang / Malam Jam", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary,
                                selectedLabelColor = cs.onPrimary
                            ),
                            label = { Text(sch.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Kursor Peta dan Profil Rute", style = MaterialTheme.typography.labelLarge, color = cs.onSurface)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary,
                                selectedLabelColor = cs.onPrimary
                            ),
                            label = { Text(veh.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoutingProfile.entries.forEach { prof ->
                        FilterChip(
                            selected = routingProfile == prof,
                            onClick = {
                                routingProfile = prof
                                if (stops.isNotEmpty()) recomputeRoute(stops, prof)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = cs.primary,
                                selectedLabelColor = cs.onPrimary
                            ),
                            label = { Text(prof.label) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = cs.outline)
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Panduan Suara (TTS Indonesia)",
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface
                        )
                        Text(
                            text = "Belokan, kamera ETLE, batas kecepatan, dan auto re-route",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = voiceEnabled,
                        onCheckedChange = { enabled ->
                            NavigationForegroundService.voiceEnabled = enabled
                            wearBridge.setVoiceMuted(!enabled, notifyWatch = true)
                        }
                    )
                }
            }

            // 6. Collapsible Wear Engine Telemetry Inspector
            if (lastPacketJson != null) {
                InstrumentPanel {
                    val bytes = wearState.lastPacketBytes
                    val ratio = (bytes / 1024f).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTelemetry = !showTelemetry }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Telemetri Wear Engine v3",
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface
                            )
                            Text(
                                text = "$bytes / 1024 byte · ${if (showTelemetry) "Ketuk untuk tutup" else "Ketuk untuk lihat JSON"}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = if (bytes > 960) cs.error else SignalEmerald,
                        trackColor = cs.surfaceVariant
                    )
                    if (showTelemetry) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = lastPacketJson!!,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun InstrumentPanel(content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun ActiveNavHudBanner(packet: WatchNavPacket) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.primaryContainer,
        border = BorderStroke(1.dp, cs.primary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Baseline
            ) {
                Text(
                    text = "${packet.distanceToTurnMeters} m",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onPrimaryContainer
                )
                Text(
                    text = "Tiba ${packet.arrivalClock} · ${packet.etaMinutes} mnt",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onPrimaryContainer
                )
            }
            Text(
                text = "${packet.maneuver.spokenId.replaceFirstChar { it.uppercase() }} ke ${packet.streetName}",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = cs.onPrimaryContainer
            )
            if (packet.nextManeuver != null && packet.nextDistanceMeters != null) {
                Text(
                    text = "Berikutnya: ${packet.nextDistanceMeters} m · ${packet.nextManeuver.spokenId}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onPrimaryContainer
                )
            }
            if (packet.laneGuidance != null) {
                Text(
                    text = "Lajur disarankan: ${packet.laneGuidance}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = cs.onPrimaryContainer
                )
            }
            if (packet.etleCameraAhead != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = cs.error
                ) {
                    Text(
                        text = "Kamera ETLE ${packet.etleCameraAhead.first} m di depan · Batas ${packet.etleCameraAhead.second} km/h",
                        color = cs.onError,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Text(
                text = "Kecepatan ${packet.speedKmh}/${packet.speedLimitKmh} km/h · Sisa ${packet.remainingMeters} m",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = cs.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun TripSummaryPanel(summary: TripSummary) {
    val cs = MaterialTheme.colorScheme
    InstrumentPanel {
        Text(
            text = "Ringkasan Perjalanan Terakhir",
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
            color = SignalEmerald
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricTile("Jarak", "${String.format("%.1f", summary.distanceMeters / 1000.0)} km", Modifier.weight(1f))
            MetricTile("Durasi", "${summary.durationMinutes} mnt", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetricTile("Rata-rata", "${summary.avgSpeedKmh} km/h", Modifier.weight(1f))
            MetricTile("Maksimal", "${summary.maxSpeedKmh} km/h", Modifier.weight(1f))
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceVariant)
            .border(1.dp, cs.outline, RoundedCornerShape(12.dp))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurface
        )
    }
}

@Composable
fun OsmRoutePreviewMap(route: NavRoute?, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val (initialCenter, _) = resolveBestOrigin(ctx)
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(15.5)
                controller.setCenter(GeoPoint(initialCenter.lat, initialCenter.lon))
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
