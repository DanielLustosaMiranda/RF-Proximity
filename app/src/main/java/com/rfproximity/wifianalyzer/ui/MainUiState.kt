package com.rfproximity.wifianalyzer.ui

import com.rfproximity.wifianalyzer.domain.model.BeepParams
import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.SignalSample
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import com.rfproximity.wifianalyzer.domain.model.WifiEnvironmentState
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath

data class TrackingSessionState(
    val environment: WifiEnvironmentState = WifiEnvironmentState(),
    val target: TrackingTarget = TrackingTarget.ConnectedNetwork,
    val isReadingPaused: Boolean = false,
    val isBeepEnabled: Boolean = false,
    val runInBackground: Boolean = false,
    val isUiForeground: Boolean = false,
    val thresholdDbm: Int = RfSignalMath.DEFAULT_THRESHOLD_DBM,
    val useEmaSmoothing: Boolean = true,
    val bandFilter: WifiBand? = null,
    val spectrumBand: WifiBand = WifiBand.BAND_2_4_GHZ,
    val currentRawRssiDbm: Int? = null,
    val currentSmoothedRssiDbm: Float? = null,
    val effectiveRssiDbm: Float? = null,
    val proximityPercent: Int = 0,
    val proximityTier: ProximityTier = ProximityTier.WEAK,
    val activeSourceLabel: String = "Rede conectada",
    val activeSourceDetail: String = "Aguardando sinal",
    val signalHistory: List<SignalSample> = emptyList(),
    val beepParams: BeepParams = BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f),
    val beepPulseCount: Long = 0L,
    val mediaVolumePercent: Int = 100,
    val azimuthDegrees: Float? = null,
    val isOrientationSensorAvailable: Boolean = false,
    val polarBinsDbm: List<Float?> = List(POLAR_BIN_COUNT) { null }
) {
    val isEffectivelyActive: Boolean
        get() = !isReadingPaused && (isUiForeground || runInBackground)

    val isMediaMuted: Boolean
        get() = mediaVolumePercent <= 0

    companion object {
        const val POLAR_BIN_COUNT = 36
    }
}
