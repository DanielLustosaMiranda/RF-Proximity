package com.rfproximity.wifianalyzer.domain.rf

import com.rfproximity.wifianalyzer.domain.model.BeepParams
import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.ScanThrottleState
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object RfSignalMath {

    const val MIN_PLAUSIBLE_RSSI_DBM = -110
    const val MAX_PLAUSIBLE_RSSI_DBM = -10
    const val DISPLAY_MIN_RSSI_DBM = -95
    const val DISPLAY_MAX_RSSI_DBM = -30
    const val DEFAULT_THRESHOLD_DBM = -85
    const val STRONG_REFERENCE_DBM = -35

    const val MIN_BEEP_INTERVAL_MS = 110L
    const val MAX_BEEP_INTERVAL_MS = 1200L
    const val MIN_BEEP_FREQ_HZ = 520f
    const val MAX_BEEP_FREQ_HZ = 1480f

    const val SCAN_WINDOW_MS = 120_000L
    const val MAX_FOREGROUND_SCANS_PER_WINDOW = 4

    fun isPlausibleRssi(rssiDbm: Int): Boolean =
        rssiDbm in MIN_PLAUSIBLE_RSSI_DBM..MAX_PLAUSIBLE_RSSI_DBM

    fun frequencyToBand(frequencyMhz: Int): WifiBand = when (frequencyMhz) {
        in 2400..2500 -> WifiBand.BAND_2_4_GHZ
        in 5150..5925 -> WifiBand.BAND_5_GHZ
        in 5926..7125 -> WifiBand.BAND_6_GHZ
        else -> WifiBand.UNKNOWN
    }

    fun frequencyToChannel(frequencyMhz: Int): Int = when {
        frequencyMhz == 2484 -> 14
        frequencyMhz in 2412..2472 && (frequencyMhz - 2407) % 5 == 0 ->
            (frequencyMhz - 2407) / 5
        frequencyMhz in 5160..5885 && (frequencyMhz - 5000) % 5 == 0 ->
            (frequencyMhz - 5000) / 5
        frequencyMhz == 5935 -> 2
        frequencyMhz in 5955..7115 && (frequencyMhz - 5950) % 5 == 0 ->
            (frequencyMhz - 5950) / 5
        else -> -1
    }

    fun normalizeProximity(
        rssiDbm: Float,
        minDbm: Int = DISPLAY_MIN_RSSI_DBM,
        maxDbm: Int = DISPLAY_MAX_RSSI_DBM
    ): Float {
        require(maxDbm > minDbm) { "maxDbm ($maxDbm) must exceed minDbm ($minDbm)" }
        return ((rssiDbm - minDbm) / (maxDbm - minDbm).toFloat()).coerceIn(0f, 1f)
    }

    fun proximityPercent(rssiDbm: Float): Int =
        (normalizeProximity(rssiDbm) * 100f).roundToInt().coerceIn(0, 100)

    fun classifyProximity(rssiDbm: Float): ProximityTier = when {
        rssiDbm >= -42f -> ProximityTier.IMMEDIATE
        rssiDbm >= -54f -> ProximityTier.VERY_CLOSE
        rssiDbm >= -66f -> ProximityTier.CLOSE
        rssiDbm >= -76f -> ProximityTier.MEDIUM
        rssiDbm >= -86f -> ProximityTier.FAR
        else -> ProximityTier.WEAK
    }

    fun applyEma(previous: Float?, currentRssiDbm: Int, alpha: Float = 0.38f): Float {
        require(alpha in 0.05f..1.0f) { "EMA alpha ($alpha) must be in [0.05, 1.0]" }
        val current = currentRssiDbm.toFloat()
        return if (previous == null) current else previous + alpha * (current - previous)
    }

    fun computeBeepParams(
        rssiDbm: Float,
        thresholdDbm: Int,
        strongRefDbm: Int = STRONG_REFERENCE_DBM
    ): BeepParams {
        require(thresholdDbm in MIN_PLAUSIBLE_RSSI_DBM..MAX_PLAUSIBLE_RSSI_DBM) {
            "Threshold $thresholdDbm dBm outside valid range"
        }
        if (rssiDbm < thresholdDbm.toFloat()) {
            return BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f)
        }
        val ceilingDbm = maxOf(strongRefDbm, thresholdDbm + 10)
        val linear = ((rssiDbm - thresholdDbm) / (ceilingDbm - thresholdDbm).toFloat())
            .coerceIn(0f, 1f)
        // Slight sub-linear curve makes cadence increase noticeably in mid-range (-75..-45 dBm).
        val curved = linear.pow(0.85f)
        val intervalMs = (MAX_BEEP_INTERVAL_MS - (MAX_BEEP_INTERVAL_MS - MIN_BEEP_INTERVAL_MS) * curved)
            .roundToLong()
            .coerceIn(MIN_BEEP_INTERVAL_MS, MAX_BEEP_INTERVAL_MS)
        val frequencyHz = (MIN_BEEP_FREQ_HZ + (MAX_BEEP_FREQ_HZ - MIN_BEEP_FREQ_HZ) * linear)
            .coerceIn(MIN_BEEP_FREQ_HZ, MAX_BEEP_FREQ_HZ)

        return BeepParams(
            active = true,
            intervalMs = intervalMs,
            frequencyHz = frequencyHz
        )
    }

    fun computeThrottleState(
        scanTimestampsMs: List<Long>,
        nowMs: Long,
        isScanning: Boolean,
        lastScanWasCached: Boolean,
        lastScanTimestampMs: Long?
    ): ScanThrottleState {
        val windowStart = nowMs - SCAN_WINDOW_MS
        val recentScans = scanTimestampsMs.filter { it >= windowStart }
        val isOverQuota = recentScans.size >= MAX_FOREGROUND_SCANS_PER_WINDOW
        val nextSlotInSec = if (isOverQuota) {
            val oldestInWindow = recentScans.min()
            val remainingMs = (oldestInWindow + SCAN_WINDOW_MS - nowMs).coerceAtLeast(0L)
            ceil(remainingMs / 1000.0).toInt().coerceAtLeast(1)
        } else {
            0
        }
        return ScanThrottleState(
            scansInWindow = recentScans.size,
            maxScansPerWindow = MAX_FOREGROUND_SCANS_PER_WINDOW,
            windowMs = SCAN_WINDOW_MS,
            nextSlotAvailableInSec = nextSlotInSec,
            isThrottled = isOverQuota || lastScanWasCached,
            lastScanWasCached = lastScanWasCached,
            lastScanTimestampMs = lastScanTimestampMs,
            isScanning = isScanning
        )
    }

    fun parseSecurityLabel(capabilities: String): String = when {
        capabilities.contains("SAE", ignoreCase = true) ||
            capabilities.contains("WPA3", ignoreCase = true) -> "WPA3"
        capabilities.contains("WPA2", ignoreCase = true) ||
            capabilities.contains("RSN", ignoreCase = true) -> "WPA2"
        capabilities.contains("WPA", ignoreCase = true) -> "WPA"
        capabilities.contains("WEP", ignoreCase = true) -> "WEP"
        capabilities.contains("OWE", ignoreCase = true) -> "OWE"
        else -> "Aberta"
    }

    fun sanitizeSsid(rawSsid: String?): String {
        val cleaned = rawSsid?.trim()?.removeSurrounding("\"") ?: ""
        return when {
            cleaned.isEmpty() -> "SSID oculto"
            cleaned.equals("<unknown ssid>", ignoreCase = true) -> "SSID restrito"
            else -> cleaned
        }
    }

    fun azimuthToPolarBin(azimuthDegrees: Float, binCount: Int = 36): Int {
        require(binCount > 0) { "binCount ($binCount) must be positive" }
        val normalized = ((azimuthDegrees % 360f) + 360f) % 360f
        val binWidth = 360f / binCount
        return (normalized / binWidth).toInt().coerceIn(0, binCount - 1)
    }
}
