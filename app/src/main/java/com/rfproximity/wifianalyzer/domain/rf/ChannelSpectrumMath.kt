package com.rfproximity.wifianalyzer.domain.rf

import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class ChannelTick(
    val channel: Int,
    val frequencyMhz: Float
)

data class BandSpectrumSpec(
    val band: WifiBand,
    val minFreqMhz: Float,
    val maxFreqMhz: Float,
    val axisTicks: List<ChannelTick>,
    val candidateChannels: List<ChannelTick>
)

enum class ChannelCongestionLevel(val label: String) {
    CLEAN("Livre"),
    MODERATE("Moderado"),
    CROWDED("Congestionado")
}

data class ChannelRecommendation(
    val channel: Int,
    val frequencyMhz: Float,
    val interferenceScore: Float,
    val overlappingApCount: Int,
    val congestionLevel: ChannelCongestionLevel
)

object ChannelSpectrumMath {

    const val SPECTRUM_FLOOR_DBM = -100f
    const val SPECTRUM_CEIL_DBM = -25f

    private val SPEC_2_4_GHZ = BandSpectrumSpec(
        band = WifiBand.BAND_2_4_GHZ,
        minFreqMhz = 2400f,
        maxFreqMhz = 2496f,
        axisTicks = listOf(1, 3, 6, 9, 11, 14).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_2_4_GHZ, ch))
        },
        candidateChannels = (1..11).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_2_4_GHZ, ch))
        }
    )

    private val SPEC_5_GHZ = BandSpectrumSpec(
        band = WifiBand.BAND_5_GHZ,
        minFreqMhz = 5150f,
        maxFreqMhz = 5895f,
        axisTicks = listOf(36, 48, 64, 100, 120, 140, 149, 165).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_5_GHZ, ch))
        },
        candidateChannels = listOf(36, 40, 44, 48, 149, 153, 157, 161, 165).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_5_GHZ, ch))
        }
    )

    private val SPEC_6_GHZ = BandSpectrumSpec(
        band = WifiBand.BAND_6_GHZ,
        minFreqMhz = 5925f,
        maxFreqMhz = 7125f,
        axisTicks = listOf(1, 37, 69, 101, 133, 165, 197, 229).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_6_GHZ, ch))
        },
        candidateChannels = listOf(5, 21, 37, 53, 69, 85, 101, 117, 133, 149, 165, 181, 197, 213).map { ch ->
            ChannelTick(ch, channelToFrequencyMhz(WifiBand.BAND_6_GHZ, ch))
        }
    )

    fun specForBand(band: WifiBand): BandSpectrumSpec = when (band) {
        WifiBand.BAND_2_4_GHZ -> SPEC_2_4_GHZ
        WifiBand.BAND_5_GHZ -> SPEC_5_GHZ
        WifiBand.BAND_6_GHZ -> SPEC_6_GHZ
        WifiBand.UNKNOWN -> SPEC_2_4_GHZ
    }

    fun channelToFrequencyMhz(band: WifiBand, channel: Int): Float = when (band) {
        WifiBand.BAND_2_4_GHZ -> if (channel == 14) 2484f else 2407f + channel * 5f
        WifiBand.BAND_5_GHZ -> 5000f + channel * 5f
        WifiBand.BAND_6_GHZ -> if (channel == 2) 5935f else 5950f + channel * 5f
        WifiBand.UNKNOWN -> 2407f + channel * 5f
    }

    /**
     * Evaluates the parabolic OFDM spectral mask amplitude in dBm at [sampleFreqMhz]
     * for an AP centered at [centerFreqMhz] with nominal [channelWidthMhz].
     */
    fun evaluateSpectralDbm(
        sampleFreqMhz: Float,
        centerFreqMhz: Float,
        channelWidthMhz: Int,
        peakRssiDbm: Int
    ): Float {
        val halfWidth = (channelWidthMhz.coerceAtLeast(20) / 2f) + 2f
        val offset = (sampleFreqMhz - centerFreqMhz) / halfWidth
        if (offset <= -1f || offset >= 1f) return SPECTRUM_FLOOR_DBM
        val height = (peakRssiDbm.toFloat() - SPECTRUM_FLOOR_DBM).coerceAtLeast(0f)
        val factor = (1f - offset * offset).coerceIn(0f, 1f)
        return (SPECTRUM_FLOOR_DBM + height * factor).coerceIn(SPECTRUM_FLOOR_DBM, SPECTRUM_CEIL_DBM)
    }

    fun recommendBestChannels(
        band: WifiBand,
        apsInBand: List<WifiApInfo>,
        limit: Int = 3
    ): List<ChannelRecommendation> {
        require(limit > 0) { "limit ($limit) must be positive" }
        val spec = specForBand(band)

        return spec.candidateChannels
            .map { candidate ->
                val candLow = candidate.frequencyMhz - 10f
                val candHigh = candidate.frequencyMhz + 10f

                var totalInterference = 0f
                var overlapCount = 0

                for (ap in apsInBand) {
                    val halfBw = ap.channelWidthMhz.coerceAtLeast(20) / 2f
                    val apLow = ap.centerFrequencyMhz - halfBw
                    val apHigh = ap.centerFrequencyMhz + halfBw
                    val overlapMhz = (min(candHigh, apHigh) - max(candLow, apLow)).coerceAtLeast(0f)
                    if (overlapMhz > 0f) {
                        overlapCount++
                        val overlapRatio = overlapMhz / 20f
                        // Convert dBm to normalized mW-like linear weight so strong nearby APs dominate interference.
                        val linearStrength = 10.0.pow((ap.rssiDbm + 100.0) / 20.0).toFloat()
                        totalInterference += overlapRatio * linearStrength
                    }
                }

                val congestion = when {
                    overlapCount == 0 || totalInterference < 2.5f -> ChannelCongestionLevel.CLEAN
                    totalInterference < 12f -> ChannelCongestionLevel.MODERATE
                    else -> ChannelCongestionLevel.CROWDED
                }

                ChannelRecommendation(
                    channel = candidate.channel,
                    frequencyMhz = candidate.frequencyMhz,
                    interferenceScore = totalInterference,
                    overlappingApCount = overlapCount,
                    congestionLevel = congestion
                )
            }
            .sortedWith(
                compareBy<ChannelRecommendation> { it.interferenceScore }
                    .thenBy { it.overlappingApCount }
                    .thenBy { it.channel }
            )
            .take(limit)
    }
}
