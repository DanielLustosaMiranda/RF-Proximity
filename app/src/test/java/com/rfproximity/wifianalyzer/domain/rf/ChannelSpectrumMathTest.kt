package com.rfproximity.wifianalyzer.domain.rf

import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelSpectrumMathTest {

    @Test
    fun `evaluates parabolic spectral mask peaking at center and dropping at channel edges`() {
        val peak = ChannelSpectrumMath.evaluateSpectralDbm(
            sampleFreqMhz = 2437f,
            centerFreqMhz = 2437f,
            channelWidthMhz = 20,
            peakRssiDbm = -48
        )
        val shoulder = ChannelSpectrumMath.evaluateSpectralDbm(
            sampleFreqMhz = 2443f,
            centerFreqMhz = 2437f,
            channelWidthMhz = 20,
            peakRssiDbm = -48
        )
        val outside = ChannelSpectrumMath.evaluateSpectralDbm(
            sampleFreqMhz = 2462f,
            centerFreqMhz = 2437f,
            channelWidthMhz = 20,
            peakRssiDbm = -48
        )

        assertEquals(-48f, peak, 0.01f)
        assertTrue(shoulder < peak && shoulder > ChannelSpectrumMath.SPECTRUM_FLOOR_DBM)
        assertEquals(ChannelSpectrumMath.SPECTRUM_FLOOR_DBM, outside, 0.01f)
    }

    @Test
    fun `recommends clean non-overlapping 2_4GHz channels when channel 1 and 6 are crowded`() {
        val crowdedAps = listOf(
            fakeAp(bssid = "aa:01", freq = 2412, width = 20, rssi = -45),
            fakeAp(bssid = "aa:02", freq = 2412, width = 20, rssi = -55),
            fakeAp(bssid = "aa:03", freq = 2437, width = 20, rssi = -50)
        )

        val recommendations = ChannelSpectrumMath.recommendBestChannels(
            band = WifiBand.BAND_2_4_GHZ,
            apsInBand = crowdedAps,
            limit = 3
        )

        assertEquals(3, recommendations.size)
        assertTrue(recommendations.first().channel in listOf(10, 11))
        assertEquals(0, recommendations.first().overlappingApCount)
        assertEquals(ChannelCongestionLevel.CLEAN, recommendations.first().congestionLevel)
    }

    @Test
    fun `accounts for wide 80MHz channel overlap on 5GHz band`() {
        val ap80Mhz = fakeAp(
            bssid = "bb:01",
            freq = 5180,
            centerFreq = 5210,
            width = 80,
            rssi = -42,
            band = WifiBand.BAND_5_GHZ
        )

        val recommendations = ChannelSpectrumMath.recommendBestChannels(
            band = WifiBand.BAND_5_GHZ,
            apsInBand = listOf(ap80Mhz),
            limit = 3
        )

        // Channels 36..48 are all covered by the 80 MHz block centered at 5210 MHz,
        // so clean channels must come from 149..165.
        assertTrue(recommendations.all { it.channel >= 149 })
        assertTrue(recommendations.all { it.overlappingApCount == 0 })
    }

    private fun fakeAp(
        bssid: String,
        freq: Int,
        width: Int,
        rssi: Int,
        centerFreq: Int = freq,
        band: WifiBand = WifiBand.BAND_2_4_GHZ
    ) = WifiApInfo(
        bssid = bssid,
        ssid = "TestAP",
        rssiDbm = rssi,
        frequencyMhz = freq,
        centerFrequencyMhz = centerFreq,
        channel = RfSignalMath.frequencyToChannel(freq),
        band = band,
        securityLabel = "WPA2",
        channelWidthMhz = width,
        proximityPercent = RfSignalMath.proximityPercent(rssi.toFloat()),
        proximityTier = RfSignalMath.classifyProximity(rssi.toFloat()),
        isConnected = false,
        timestampMs = 0L
    )
}
