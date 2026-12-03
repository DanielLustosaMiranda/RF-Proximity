package com.rfproximity.wifianalyzer.domain.rf

import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RfSignalMathTest {

    @Test
    fun `maps 2_4GHz 5GHz and 6GHz frequencies to exact channels and bands`() {
        assertEquals(WifiBand.BAND_2_4_GHZ, RfSignalMath.frequencyToBand(2412))
        assertEquals(1, RfSignalMath.frequencyToChannel(2412))
        assertEquals(4, RfSignalMath.frequencyToChannel(2427))
        assertEquals(14, RfSignalMath.frequencyToChannel(2484))

        assertEquals(WifiBand.BAND_5_GHZ, RfSignalMath.frequencyToBand(5180))
        assertEquals(36, RfSignalMath.frequencyToChannel(5180))
        assertEquals(149, RfSignalMath.frequencyToChannel(5745))

        assertEquals(WifiBand.BAND_6_GHZ, RfSignalMath.frequencyToBand(5955))
        assertEquals(2, RfSignalMath.frequencyToChannel(5935))
        assertEquals(1, RfSignalMath.frequencyToChannel(5955))
        assertEquals(37, RfSignalMath.frequencyToChannel(6135))
    }

    @Test
    fun `filters implausible Android sentinel RSSI values`() {
        assertFalse(RfSignalMath.isPlausibleRssi(-127))
        assertFalse(RfSignalMath.isPlausibleRssi(0))
        assertTrue(RfSignalMath.isPlausibleRssi(-62))
    }

    @Test
    fun `beep remains silent below threshold and accelerates as signal increases`() {
        val below = RfSignalMath.computeBeepParams(rssiDbm = -88f, thresholdDbm = -85)
        assertFalse(below.active)

        val weak = RfSignalMath.computeBeepParams(rssiDbm = -82f, thresholdDbm = -85)
        val medium = RfSignalMath.computeBeepParams(rssiDbm = -60f, thresholdDbm = -85)
        val strong = RfSignalMath.computeBeepParams(rssiDbm = -35f, thresholdDbm = -85)

        assertTrue(weak.active && medium.active && strong.active)
        assertTrue(weak.intervalMs > medium.intervalMs)
        assertTrue(medium.intervalMs > strong.intervalMs)
        assertTrue(weak.frequencyHz < medium.frequencyHz)
        assertTrue(medium.frequencyHz < strong.frequencyHz)
        assertEquals(RfSignalMath.MIN_BEEP_INTERVAL_MS, strong.intervalMs)
    }

    @Test
    fun `tracks 4 scans per 2 minute window and calculates next available slot`() {
        val now = 200_000L
        val timestamps = listOf(100_000L, 120_000L, 150_000L, 180_000L)
        val state = RfSignalMath.computeThrottleState(
            scanTimestampsMs = timestamps,
            nowMs = now,
            isScanning = false,
            lastScanWasCached = false,
            lastScanTimestampMs = now
        )
        assertEquals(4, state.scansInWindow)
        assertEquals(0, state.remainingScans)
        assertTrue(state.isThrottled)
        assertEquals(20, state.nextSlotAvailableInSec)
    }

    @Test
    fun `EMA smoothing dampens step jumps while converging toward input`() {
        val initial = RfSignalMath.applyEma(null, -80, alpha = 0.4f)
        assertEquals(-80f, initial, 0.01f)

        val step1 = RfSignalMath.applyEma(initial, -50, alpha = 0.4f)
        assertEquals(-68f, step1, 0.01f)

        val step2 = RfSignalMath.applyEma(step1, -50, alpha = 0.4f)
        assertEquals(-60.8f, step2, 0.01f)
    }

    @Test
    fun `classifies proximity tiers monotonically`() {
        assertEquals(ProximityTier.IMMEDIATE, RfSignalMath.classifyProximity(-38f))
        assertEquals(ProximityTier.VERY_CLOSE, RfSignalMath.classifyProximity(-50f))
        assertEquals(ProximityTier.CLOSE, RfSignalMath.classifyProximity(-62f))
        assertEquals(ProximityTier.MEDIUM, RfSignalMath.classifyProximity(-72f))
        assertEquals(ProximityTier.FAR, RfSignalMath.classifyProximity(-82f))
        assertEquals(ProximityTier.WEAK, RfSignalMath.classifyProximity(-92f))
    }

    @Test
    fun `maps azimuth degrees across wrap-around into 36 polar bins`() {
        assertEquals(0, RfSignalMath.azimuthToPolarBin(0f))
        assertEquals(0, RfSignalMath.azimuthToPolarBin(360f))
        assertEquals(35, RfSignalMath.azimuthToPolarBin(359.5f))
        assertEquals(35, RfSignalMath.azimuthToPolarBin(-5f))
        assertEquals(18, RfSignalMath.azimuthToPolarBin(180f))
    }
}
