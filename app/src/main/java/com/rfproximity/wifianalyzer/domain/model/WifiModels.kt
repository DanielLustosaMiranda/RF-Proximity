package com.rfproximity.wifianalyzer.domain.model

enum class WifiBand(val label: String) {
    BAND_2_4_GHZ("2.4 GHz"),
    BAND_5_GHZ("5 GHz"),
    BAND_6_GHZ("6 GHz"),
    UNKNOWN("Outra")
}

enum class ProximityTier(val label: String) {
    IMMEDIATE("Imediato"),
    VERY_CLOSE("Muito próximo"),
    CLOSE("Próximo"),
    MEDIUM("Médio"),
    FAR("Distante"),
    WEAK("Muito fraco")
}

data class ConnectedWifiInfo(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val band: WifiBand,
    val linkSpeedMbps: Int,
    val timestampMs: Long
)

data class WifiApInfo(
    val bssid: String,
    val ssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val centerFrequencyMhz: Int,
    val channel: Int,
    val band: WifiBand,
    val securityLabel: String,
    val channelWidthMhz: Int,
    val proximityPercent: Int,
    val proximityTier: ProximityTier,
    val isConnected: Boolean,
    val timestampMs: Long
)

sealed interface TrackingTarget {
    data object ConnectedNetwork : TrackingTarget
    data class SpecificAp(
        val bssid: String,
        val displaySsid: String
    ) : TrackingTarget
}

data class SignalSample(
    val timestampMs: Long,
    val rawRssiDbm: Int,
    val smoothedRssiDbm: Float
)

data class ScanThrottleState(
    val scansInWindow: Int = 0,
    val maxScansPerWindow: Int = 4,
    val windowMs: Long = 120_000L,
    val nextSlotAvailableInSec: Int = 0,
    val isThrottled: Boolean = false,
    val lastScanWasCached: Boolean = false,
    val lastScanTimestampMs: Long? = null,
    val isScanning: Boolean = false
) {
    val remainingScans: Int
        get() = (maxScansPerWindow - scansInWindow).coerceAtLeast(0)
}

data class WifiEnvironmentState(
    val hasRequiredPermissions: Boolean = false,
    val missingPermissions: List<String> = emptyList(),
    val isWifiEnabled: Boolean = false,
    val isLocationEnabled: Boolean = false,
    val connectedWifi: ConnectedWifiInfo? = null,
    val nearbyAps: List<WifiApInfo> = emptyList(),
    val throttleState: ScanThrottleState = ScanThrottleState(),
    val lastError: String? = null
)

data class BeepParams(
    val active: Boolean,
    val intervalMs: Long,
    val frequencyHz: Float
)
