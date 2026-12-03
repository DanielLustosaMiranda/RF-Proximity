package com.rfproximity.wifianalyzer.data.wifi

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.rfproximity.wifianalyzer.domain.model.ConnectedWifiInfo
import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiEnvironmentState
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class WifiMonitorRepository(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager: WifiManager =
        requireNotNull(appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager) {
            "Dispositivo sem suporte a WifiManager"
        }
    private val connectivityManager: ConnectivityManager =
        requireNotNull(appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager) {
            "Dispositivo sem suporte a ConnectivityManager"
        }
    private val locationManager: LocationManager =
        requireNotNull(appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager) {
            "Dispositivo sem suporte a LocationManager"
        }

    // Serialized off-main-thread dispatcher keeps all WifiManager Binder IPC sequential and non-blocking.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val _state = MutableStateFlow(WifiEnvironmentState())
    val state: StateFlow<WifiEnvironmentState> = _state.asStateFlow()

    @Volatile
    private var latestCallbackWifiInfo: WifiInfo? = null

    @Volatile
    private var isWifiTransportActive = false

    @Volatile
    private var isMonitoring = false

    private val scanAttemptTimestamps = mutableListOf<Long>()
    private var isScanning = false
    private var lastScanWasCached = false
    private var lastScanTimestampMs: Long? = null
    private var lastError: String? = null

    private var pollingJob: Job? = null
    private var autoScanJob: Job? = null
    private var receiversRegistered = false
    private var networkCallbackRegistered = false

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> {
                    val updated = intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false)
                    scope.launch {
                        isScanning = false
                        lastScanWasCached = !updated
                        if (updated) {
                            lastScanTimestampMs = System.currentTimeMillis()
                        }
                        Log.d(
                            TAG,
                            "Scan results received: updated=$updated, cached=$lastScanWasCached"
                        )
                        refreshSnapshot()
                    }
                }
                WifiManager.WIFI_STATE_CHANGED_ACTION,
                LocationManager.MODE_CHANGED_ACTION,
                LocationManager.PROVIDERS_CHANGED_ACTION -> {
                    scope.launch { refreshSnapshot() }
                }
            }
        }
    }

    private val wifiNetworkCallback: ConnectivityManager.NetworkCallback =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
                override fun onAvailable(network: Network) {
                    isWifiTransportActive = true
                    scope.launch { refreshSnapshot() }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    isWifiTransportActive = true
                    latestCallbackWifiInfo = networkCapabilities.transportInfo as? WifiInfo
                    scope.launch { refreshSnapshot() }
                }

                override fun onLost(network: Network) {
                    isWifiTransportActive = false
                    latestCallbackWifiInfo = null
                    scope.launch { refreshSnapshot() }
                }
            }
        } else {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    isWifiTransportActive = true
                    scope.launch { refreshSnapshot() }
                }

                override fun onLost(network: Network) {
                    isWifiTransportActive = false
                    latestCallbackWifiInfo = null
                    scope.launch { refreshSnapshot() }
                }
            }
        }

    fun startMonitoring() {
        if (isMonitoring) {
            scope.launch { refreshSnapshot() }
            return
        }
        isMonitoring = true
        registerSystemObservers()

        pollingJob = scope.launch {
            while (isActive) {
                refreshSnapshot()
                delay(CONNECTED_POLL_INTERVAL_MS)
            }
        }

        autoScanJob = scope.launch {
            // Perform an initial scan right after monitoring begins, then pace within Android's 4/2min budget.
            performScan(userInitiated = false)
            while (isActive) {
                delay(AUTO_SCAN_INTERVAL_MS)
                performScan(userInitiated = false)
            }
        }
        Log.i(TAG, "Wi-Fi monitoring started")
    }

    fun stopMonitoring() {
        if (!isMonitoring) return
        isMonitoring = false
        pollingJob?.cancel()
        pollingJob = null
        autoScanJob?.cancel()
        autoScanJob = null
        unregisterSystemObservers()
        Log.i(TAG, "Wi-Fi monitoring stopped")
    }

    fun release() {
        stopMonitoring()
        scope.coroutineContext[Job]?.cancel()
    }

    fun refreshPermissionsAndEnvironment() {
        scope.launch { refreshSnapshot() }
    }

    fun requestScan(userInitiated: Boolean = true) {
        scope.launch {
            performScan(userInitiated)
        }
    }

    private fun performScan(userInitiated: Boolean) {
        val missing = missingPermissions()
        if (missing.isNotEmpty() || !wifiManager.isWifiEnabled || !isLocationEnabled()) {
            refreshSnapshot()
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        pruneOldScanTimestamps(nowElapsed)
        val currentThrottle = RfSignalMath.computeThrottleState(
            scanTimestampsMs = scanAttemptTimestamps.toList(),
            nowMs = nowElapsed,
            isScanning = isScanning,
            lastScanWasCached = lastScanWasCached,
            lastScanTimestampMs = lastScanTimestampMs
        )

        if (currentThrottle.scansInWindow >= RfSignalMath.MAX_FOREGROUND_SCANS_PER_WINDOW && !userInitiated) {
            lastScanWasCached = true
            refreshSnapshot()
            return
        }

        isScanning = true
        lastError = null
        refreshSnapshot()

        val started = try {
            @Suppress("DEPRECATION")
            wifiManager.startScan()
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException on startScan", se)
            isScanning = false
            lastError = "Permissão negada pelo sistema ao iniciar scan: ${se.localizedMessage}"
            refreshSnapshot()
            return
        }

        if (started) {
            scanAttemptTimestamps.add(nowElapsed)
            lastScanWasCached = false
            Log.d(TAG, "startScan() accepted by Android")
        } else {
            isScanning = false
            lastScanWasCached = true
            Log.w(TAG, "startScan() rejected/throttled by Android")
        }
        refreshSnapshot()
    }

    fun missingPermissions(): List<String> = requiredWifiPermissions().filter { permission ->
        ContextCompat.checkSelfPermission(appContext, permission) != PackageManager.PERMISSION_GRANTED
    }

    private fun registerSystemObservers() {
        if (!receiversRegistered) {
            val filter = IntentFilter().apply {
                addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
                addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    addAction(LocationManager.MODE_CHANGED_ACTION)
                } else {
                    addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
                }
            }
            ContextCompat.registerReceiver(
                appContext,
                systemReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            receiversRegistered = true
        }

        if (!networkCallbackRegistered) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            try {
                connectivityManager.registerNetworkCallback(request, wifiNetworkCallback)
                networkCallbackRegistered = true
            } catch (e: RuntimeException) {
                Log.e(TAG, "Failed to register Wi-Fi NetworkCallback", e)
                lastError = "Falha ao registrar monitor de rede Wi-Fi: ${e.localizedMessage}"
            }
        }
    }

    private fun unregisterSystemObservers() {
        if (receiversRegistered) {
            runCatching { appContext.unregisterReceiver(systemReceiver) }
            receiversRegistered = false
        }
        if (networkCallbackRegistered) {
            runCatching { connectivityManager.unregisterNetworkCallback(wifiNetworkCallback) }
            networkCallbackRegistered = false
        }
    }

    private fun refreshSnapshot() {
        val missing = missingPermissions()
        val hasPermissions = missing.isEmpty()
        val wifiEnabled = runCatching { wifiManager.isWifiEnabled }.getOrDefault(false)
        val locationEnabled = isLocationEnabled()

        val connected = if (hasPermissions && wifiEnabled) {
            readConnectedWifi()
        } else {
            null
        }

        val aps = if (hasPermissions && wifiEnabled && locationEnabled) {
            readNearbyAps(connected?.bssid)
        } else {
            emptyList()
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val recentScans = synchronized(scanAttemptTimestamps) {
            pruneOldScanTimestamps(nowElapsed)
            scanAttemptTimestamps.toList()
        }

        val throttle = RfSignalMath.computeThrottleState(
            scanTimestampsMs = recentScans,
            nowMs = nowElapsed,
            isScanning = isScanning,
            lastScanWasCached = lastScanWasCached,
            lastScanTimestampMs = lastScanTimestampMs
        )

        _state.value = WifiEnvironmentState(
            hasRequiredPermissions = hasPermissions,
            missingPermissions = missing,
            isWifiEnabled = wifiEnabled,
            isLocationEnabled = locationEnabled,
            connectedWifi = connected,
            nearbyAps = aps,
            throttleState = throttle,
            lastError = lastError
        )
    }

    private fun readConnectedWifi(): ConnectedWifiInfo? {
        @Suppress("DEPRECATION")
        val polledInfo = runCatching { wifiManager.connectionInfo }.getOrNull()
        val cbInfo = latestCallbackWifiInfo

        // Prefer callback metadata (API 31+ FLAG_INCLUDE_LOCATION_INFO) while taking live polled RSSI.
        val effectiveInfo = polledInfo ?: cbInfo ?: return null
        val rssi = polledInfo?.rssi?.takeIf { RfSignalMath.isPlausibleRssi(it) }
            ?: cbInfo?.rssi?.takeIf { RfSignalMath.isPlausibleRssi(it) }
            ?: return null

        if (!isWifiTransportActive && polledInfo?.networkId == -1) {
            return null
        }

        val rawSsid = listOf(cbInfo?.ssid, polledInfo?.ssid)
            .firstOrNull { !it.isNullOrBlank() && !it.equals("<unknown ssid>", ignoreCase = true) }
            ?: effectiveInfo.ssid
        val bssid = listOf(cbInfo?.bssid, polledInfo?.bssid)
            .firstOrNull { !it.isNullOrBlank() && it != INVALID_BSSID }
            ?: effectiveInfo.bssid
            ?: INVALID_BSSID

        val freqMhz = effectiveInfo.frequency.takeIf { it > 0 } ?: cbInfo?.frequency ?: 0
        return ConnectedWifiInfo(
            ssid = RfSignalMath.sanitizeSsid(rawSsid),
            bssid = bssid,
            rssiDbm = rssi,
            frequencyMhz = freqMhz,
            channel = RfSignalMath.frequencyToChannel(freqMhz),
            band = RfSignalMath.frequencyToBand(freqMhz),
            linkSpeedMbps = effectiveInfo.linkSpeed.coerceAtLeast(0),
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun readNearbyAps(connectedBssid: String?): List<WifiApInfo> {
        val rawResults: List<ScanResult> = try {
            wifiManager.scanResults ?: emptyList()
        } catch (se: SecurityException) {
            Log.e(TAG, "SecurityException reading scanResults", se)
            lastError = "Acesso negado aos resultados de scan Wi-Fi."
            return emptyList()
        }

        return rawResults
            .asSequence()
            .filter { RfSignalMath.isPlausibleRssi(it.level) && !it.BSSID.isNullOrBlank() }
            .sortedByDescending { it.timestamp }
            .distinctBy { it.BSSID.lowercase() }
            .map { result ->
                val ssid = extractScanResultSsid(result)
                val freqMhz = result.frequency
                val centerFreqMhz = result.centerFreq0.takeIf { it > 0 } ?: freqMhz
                val rssi = result.level
                WifiApInfo(
                    bssid = result.BSSID,
                    ssid = ssid,
                    rssiDbm = rssi,
                    frequencyMhz = freqMhz,
                    centerFrequencyMhz = centerFreqMhz,
                    channel = RfSignalMath.frequencyToChannel(freqMhz),
                    band = RfSignalMath.frequencyToBand(freqMhz),
                    securityLabel = RfSignalMath.parseSecurityLabel(result.capabilities.orEmpty()),
                    channelWidthMhz = mapChannelWidth(result.channelWidth),
                    proximityPercent = RfSignalMath.proximityPercent(rssi.toFloat()),
                    proximityTier = RfSignalMath.classifyProximity(rssi.toFloat()),
                    isConnected = connectedBssid != null &&
                        result.BSSID.equals(connectedBssid, ignoreCase = true),
                    timestampMs = System.currentTimeMillis()
                )
            }
            .sortedWith(
                compareByDescending<WifiApInfo> { it.isConnected }
                    .thenByDescending { it.rssiDbm }
            )
            .toList()
    }

    private fun extractScanResultSsid(result: ScanResult): String {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            result.wifiSsid?.toString()
        } else {
            @Suppress("DEPRECATION")
            result.SSID
        }
        return RfSignalMath.sanitizeSsid(raw)
    }

    private fun mapChannelWidth(width: Int): Int = when (width) {
        ScanResult.CHANNEL_WIDTH_20MHZ -> 20
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ -> 160
        ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
        ScanResult.CHANNEL_WIDTH_320MHZ -> 320
        else -> 20
    }

    private fun isLocationEnabled(): Boolean =
        runCatching { LocationManagerCompat.isLocationEnabled(locationManager) }.getOrDefault(false)

    private fun pruneOldScanTimestamps(nowElapsedMs: Long) {
        synchronized(scanAttemptTimestamps) {
            val cutoff = nowElapsedMs - RfSignalMath.SCAN_WINDOW_MS
            scanAttemptTimestamps.removeAll { it < cutoff }
        }
    }

    companion object {
        private const val TAG = "RfProximityWifi"
        private const val CONNECTED_POLL_INTERVAL_MS = 300L
        private const val AUTO_SCAN_INTERVAL_MS = 32_000L
        private const val INVALID_BSSID = "02:00:00:00:00:00"

        fun requiredWifiPermissions(): Array<String> = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.NEARBY_WIFI_DEVICES)
            }
        }.toTypedArray()
    }
}
