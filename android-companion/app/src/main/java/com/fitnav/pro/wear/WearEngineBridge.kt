package com.fitnav.pro.wear

import android.content.Context
import android.util.Log
import com.fitnav.pro.BuildConfig
import com.fitnav.pro.model.TripSummary
import com.fitnav.pro.model.VehicleCursor
import com.fitnav.pro.model.WatchDisplayMode
import com.huawei.wearengine.HiWear
import com.huawei.wearengine.auth.AuthCallback
import com.huawei.wearengine.auth.Permission
import com.huawei.wearengine.device.Device
import com.huawei.wearengine.p2p.Message
import com.huawei.wearengine.p2p.P2pClient
import com.huawei.wearengine.p2p.Receiver
import com.huawei.wearengine.p2p.SendCallback
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.nio.charset.StandardCharsets

/**
 * Singleton bridge komunikasi Bluetooth P2P 2 arah (v3 Pro) antara Android dan Huawei Watch Fit 5 Pro.
 * Dipakai bersama oleh MainActivity dan NavigationForegroundService agar hanya ada satu Receiver aktif.
 */
class WearEngineBridge private constructor(
    private val appContext: Context
) {

    data class ConnectionUiState(
        val isAuthorized: Boolean = false,
        val connectedDeviceName: String? = null,
        val statusMessage: String = "Belum terhubung ke Watch Fit 5 Pro",
        val lastPacketBytes: Int = 0
    )

    companion object {
        private const val TAG = "FitNav-WearEngine"

        @Volatile
        private var instance: WearEngineBridge? = null

        fun getInstance(context: Context): WearEngineBridge {
            return instance ?: synchronized(this) {
                instance ?: WearEngineBridge(context.applicationContext).also { instance = it }
            }
        }
    }

    private val authClient by lazy { HiWear.getAuthClient(appContext) }
    private val deviceClient by lazy { HiWear.getDeviceClient(appContext) }
    private val p2pClient: P2pClient by lazy {
        HiWear.getP2pClient(appContext).apply {
            setPeerPkgName(BuildConfig.WATCH_PKG_NAME)
            setPeerFingerPrint(BuildConfig.WATCH_FINGERPRINT)
        }
    }

    private var activeDevice: Device? = null
    private var receiverRegistered = false

    private val _state = MutableStateFlow(ConnectionUiState())
    val state: StateFlow<ConnectionUiState> = _state.asStateFlow()

    private val _watchMode = MutableStateFlow(WatchDisplayMode.GNAVI_PRO)
    val watchMode: StateFlow<WatchDisplayMode> = _watchMode.asStateFlow()

    private val _isVoiceMuted = MutableStateFlow(false)
    val isVoiceMuted: StateFlow<Boolean> = _isVoiceMuted.asStateFlow()

    private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

    private val receiver = Receiver { message ->
        val raw = message.data?.toString(StandardCharsets.UTF_8).orEmpty()
        if (raw.isBlank()) return@Receiver
        runCatching {
            val json = JSONObject(raw)
            if (json.optString("t") == "cmd") {
                when (json.optString("act")) {
                    "mode" -> {
                        val modeId = json.optInt("mode", 3)
                        _watchMode.value = WatchDisplayMode.fromId(modeId)
                    }
                    "stop" -> {
                        Log.i(TAG, "Stop navigation received from Watch Fit 5 Pro")
                        _stopRequests.tryEmit(Unit)
                    }
                    "mute" -> {
                        val muted = json.optInt("muted", 0) == 1
                        Log.i(TAG, "Voice mute toggled from Watch: muted=$muted")
                        _isVoiceMuted.value = muted
                    }
                }
            }
        }
    }

    fun setVoiceMuted(muted: Boolean, notifyWatch: Boolean = true) {
        _isVoiceMuted.value = muted
        if (notifyWatch) {
            val json = JSONObject().apply {
                put("t", "cfg")
                put("muted", if (muted) 1 else 0)
            }.toString()
            sendJsonPayload(json)
        }
    }

    fun requestAuthAndConnect() {
        val callback = object : AuthCallback {
            override fun onOk(permissions: Array<Permission>?) {
                _state.value = _state.value.copy(
                    isAuthorized = true,
                    statusMessage = "Izin Wear Engine diberikan, mencari jam..."
                )
                discoverConnectedWatch()
            }

            override fun onCancel() {
                _state.value = _state.value.copy(
                    isAuthorized = false,
                    statusMessage = "Izin Wear Engine dibatalkan pengguna"
                )
            }
        }

        authClient.requestPermission(callback, Permission.DEVICE_MANAGER)
            .addOnFailureListener { err ->
                Log.e(TAG, "requestPermission failed", err)
                _state.value = _state.value.copy(
                    statusMessage = "Gagal izin Wear Engine: ${err.message} (pastikan Huawei Health terpasang)"
                )
            }
    }

    fun discoverConnectedWatch() {
        deviceClient.bondedDevices
            .addOnSuccessListener { devices ->
                val connected = devices.firstOrNull { it.isConnected }
                if (connected == null) {
                    _state.value = _state.value.copy(
                        connectedDeviceName = null,
                        statusMessage = "Tidak ada jam Huawei aktif di Huawei Health"
                    )
                    return@addOnSuccessListener
                }
                activeDevice = connected
                _state.value = _state.value.copy(
                    connectedDeviceName = connected.name,
                    statusMessage = "Terhubung: ${connected.name}"
                )
                registerWatchReceiver(connected)
                pingWatchApp(connected)
            }
            .addOnFailureListener { err ->
                Log.e(TAG, "getBondedDevices failed", err)
                _state.value = _state.value.copy(
                    statusMessage = "Gagal membaca perangkat Huawei Health: ${err.message}"
                )
            }
    }

    private fun registerWatchReceiver(device: Device) {
        if (receiverRegistered) return
        p2pClient.registerReceiver(device, receiver)
            .addOnSuccessListener { receiverRegistered = true }
            .addOnFailureListener { err -> Log.w(TAG, "registerReceiver failed: ${err.message}") }
    }

    fun pingWatchApp(device: Device? = activeDevice) {
        val target = device ?: return
        p2pClient.ping(target) { code ->
            Log.i(TAG, "Ping watch result code=$code")
            val msg = when (code) {
                202 -> "Terhubung & FitNav Pro v3 aktif di ${target.name}"
                201 -> "${target.name} terhubung (buka FitNav Pro di jam)"
                200 -> "FitNav Pro belum terinstal di ${target.name}"
                else -> "Ping ${target.name} (kode $code)"
            }
            _state.value = _state.value.copy(statusMessage = msg)
        }
    }

    fun sendDisplayConfig(
        mode: WatchDisplayMode,
        vehicleCursor: VehicleCursor,
        isNight: Boolean,
        hapticMode: Int = 1
    ) {
        _watchMode.value = mode
        val json = JSONObject().apply {
            put("t", "cfg")
            put("mode", mode.id)
            put("veh", vehicleCursor.id)
            put("nt", if (isNight) 1 else 0)
            put("hapMode", hapticMode)
        }.toString()
        sendJsonPayload(json)
    }

    fun sendTripSummary(summary: TripSummary) {
        sendJsonPayload(summary.toJson())
    }

    fun sendIdle(sourceWire: String) {
        val json = JSONObject().apply {
            put("t", "idle")
            put("src", sourceWire)
        }.toString()
        sendJsonPayload(json)
    }

    fun sendJsonPayload(json: String) {
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        _state.value = _state.value.copy(lastPacketBytes = bytes.size)

        val device = activeDevice ?: return
        if (bytes.size > 1024) {
            Log.w(TAG, "Payload melebihi batas 1 KB Wear Engine (${bytes.size} B), dibatalkan")
            return
        }

        val message = Message.Builder()
            .setPayload(bytes)
            .build()

        p2pClient.send(device, message, object : SendCallback {
            override fun onSendResult(resultCode: Int) {
                if (resultCode != 207) {
                    Log.w(TAG, "Wear Engine send resultCode=$resultCode")
                }
            }

            override fun onSendProgress(progress: Long) = Unit
        }).addOnFailureListener { err ->
            Log.e(TAG, "Wear Engine send failed", err)
        }
    }

    fun release() {
        if (receiverRegistered) {
            p2pClient.unregisterReceiver(receiver)
            receiverRegistered = false
        }
    }
}
