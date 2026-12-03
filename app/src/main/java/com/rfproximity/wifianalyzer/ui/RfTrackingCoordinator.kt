package com.rfproximity.wifianalyzer.ui

import android.content.Context
import android.media.AudioManager
import com.rfproximity.wifianalyzer.audio.ProximityBeepEngine
import com.rfproximity.wifianalyzer.data.sensor.AzimuthSensorMonitor
import com.rfproximity.wifianalyzer.data.wifi.WifiMonitorRepository
import com.rfproximity.wifianalyzer.domain.model.BeepParams
import com.rfproximity.wifianalyzer.domain.model.ProximityTier
import com.rfproximity.wifianalyzer.domain.model.SignalSample
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import com.rfproximity.wifianalyzer.domain.model.WifiEnvironmentState
import com.rfproximity.wifianalyzer.domain.rf.RfSignalMath
import com.rfproximity.wifianalyzer.service.RfProximityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RfTrackingCoordinator(
    private val appContext: Context,
    private val wifiRepository: WifiMonitorRepository,
    private val azimuthSensor: AzimuthSensorMonitor,
    private val beepEngine: ProximityBeepEngine
) {
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _sessionState = MutableStateFlow(
        TrackingSessionState(
            isOrientationSensorAvailable = azimuthSensor.isAvailable,
            mediaVolumePercent = readMediaVolumePercent()
        )
    )
    val sessionState: StateFlow<TrackingSessionState> = _sessionState.asStateFlow()

    private var smoothedRssi: Float? = null
    private var lastSampledTimestampMs: Long = 0L
    private val historyBuffer = ArrayDeque<SignalSample>(MAX_HISTORY_POINTS)
    private val polarBins = arrayOfNulls<Float>(TrackingSessionState.POLAR_BIN_COUNT)

    init {
        scope.launch {
            wifiRepository.state.collect { env ->
                handleEnvironmentSnapshot(env)
            }
        }
        scope.launch {
            beepEngine.beepPulseCount.collect { pulseCount ->
                _sessionState.update { it.copy(beepPulseCount = pulseCount) }
            }
        }
        scope.launch {
            azimuthSensor.azimuthDegrees.collect { headingDeg ->
                _sessionState.update { state ->
                    state.copy(azimuthDegrees = headingDeg)
                }
            }
        }
    }

    fun onUiStarted() {
        _sessionState.update {
            it.copy(
                isUiForeground = true,
                mediaVolumePercent = readMediaVolumePercent()
            )
        }
        wifiRepository.refreshPermissionsAndEnvironment()
        syncEngineActivation()
    }

    fun onUiStopped() {
        _sessionState.update { it.copy(isUiForeground = false) }
        syncEngineActivation()
    }

    fun onPermissionsChanged() {
        wifiRepository.refreshPermissionsAndEnvironment()
        if (_sessionState.value.isEffectivelyActive) {
            wifiRepository.requestScan(userInitiated = false)
        }
    }

    fun triggerManualScan() = wifiRepository.requestScan(userInitiated = true)

    fun setBeepEnabled(enabled: Boolean) {
        _sessionState.update {
            it.copy(
                isBeepEnabled = enabled,
                mediaVolumePercent = readMediaVolumePercent()
            )
        }
        syncAudioState()
    }

    fun playTestBeep() {
        _sessionState.update { it.copy(mediaVolumePercent = readMediaVolumePercent()) }
        beepEngine.playTestTone()
    }

    fun toggleReadingPaused() {
        _sessionState.update { it.copy(isReadingPaused = !it.isReadingPaused) }
        syncEngineActivation()
    }

    fun setThresholdDbm(thresholdDbm: Int) {
        val clamped = thresholdDbm.coerceIn(THRESHOLD_MIN_DBM, THRESHOLD_MAX_DBM)
        _sessionState.update { state ->
            val beepParams = computeCurrentBeepParams(state.effectiveRssiDbm, clamped)
            state.copy(thresholdDbm = clamped, beepParams = beepParams)
        }
        syncAudioState()
    }

    fun setUseEmaSmoothing(useEma: Boolean) {
        _sessionState.update { state ->
            val effective = if (useEma) {
                state.currentSmoothedRssiDbm
            } else {
                state.currentRawRssiDbm?.toFloat()
            }
            val beepParams = computeCurrentBeepParams(effective, state.thresholdDbm)
            state.copy(
                useEmaSmoothing = useEma,
                effectiveRssiDbm = effective,
                proximityPercent = effective?.let { RfSignalMath.proximityPercent(it) } ?: 0,
                proximityTier = effective?.let { RfSignalMath.classifyProximity(it) }
                    ?: ProximityTier.WEAK,
                beepParams = beepParams
            )
        }
        syncAudioState()
    }

    fun setBandFilter(band: WifiBand?) {
        _sessionState.update { it.copy(bandFilter = band) }
    }

    fun setSpectrumBand(band: WifiBand) {
        _sessionState.update { it.copy(spectrumBand = band) }
    }

    fun clearPolarDiagram() {
        synchronized(polarBins) {
            polarBins.fill(null)
        }
        _sessionState.update {
            it.copy(polarBinsDbm = List(TrackingSessionState.POLAR_BIN_COUNT) { null })
        }
    }

    fun selectTarget(target: TrackingTarget) {
        synchronized(historyBuffer) {
            historyBuffer.clear()
        }
        synchronized(polarBins) {
            polarBins.fill(null)
        }
        smoothedRssi = null
        lastSampledTimestampMs = 0L
        _sessionState.update {
            it.copy(
                target = target,
                signalHistory = emptyList(),
                polarBinsDbm = List(TrackingSessionState.POLAR_BIN_COUNT) { null },
                currentRawRssiDbm = null,
                currentSmoothedRssiDbm = null,
                effectiveRssiDbm = null,
                proximityPercent = 0,
                proximityTier = ProximityTier.WEAK,
                beepParams = BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f)
            )
        }
        handleEnvironmentSnapshot(wifiRepository.state.value)
    }

    fun setRunInBackground(enabled: Boolean) {
        _sessionState.update { it.copy(runInBackground = enabled) }
        if (enabled) {
            RfProximityService.start(appContext)
        } else {
            RfProximityService.stop(appContext)
        }
        syncEngineActivation()
    }

    fun disableBackgroundMode() {
        _sessionState.update { it.copy(runInBackground = false) }
        syncEngineActivation()
    }

    fun release() {
        RfProximityService.stop(appContext)
        azimuthSensor.stop()
        beepEngine.release()
        wifiRepository.release()
        scope.coroutineContext[Job]?.cancel()
    }

    private fun syncEngineActivation() {
        val state = _sessionState.value
        if (state.isEffectivelyActive) {
            wifiRepository.startMonitoring()
            if (state.isUiForeground) {
                azimuthSensor.start()
            } else {
                azimuthSensor.stop()
            }
        } else {
            wifiRepository.stopMonitoring()
            azimuthSensor.stop()
        }
        syncAudioState()
    }

    private fun syncAudioState() {
        val state = _sessionState.value
        val shouldSound = state.isEffectivelyActive && state.isBeepEnabled
        beepEngine.updateParams(state.beepParams)
        beepEngine.setEnabled(shouldSound)
    }

    private fun handleEnvironmentSnapshot(env: WifiEnvironmentState) {
        val current = _sessionState.value
        val volumePercent = readMediaVolumePercent()
        if (!current.isEffectivelyActive) {
            _sessionState.update {
                it.copy(
                    environment = env,
                    mediaVolumePercent = volumePercent
                )
            }
            syncAudioState()
            return
        }

        val resolution = resolveTargetSignal(current.target, env)

        var newRaw: Int? = null
        var newSmoothed: Float? = null
        var newEffective: Float? = null

        if (resolution.rssiDbm != null) {
            val raw = resolution.rssiDbm
            val smoothed = RfSignalMath.applyEma(smoothedRssi, raw)
            smoothedRssi = smoothed
            newRaw = raw
            newSmoothed = smoothed
            newEffective = if (current.useEmaSmoothing) smoothed else raw.toFloat()

            val sampleTime = System.currentTimeMillis()
            if (sampleTime - lastSampledTimestampMs >= MIN_HISTORY_STEP_MS) {
                lastSampledTimestampMs = sampleTime
                synchronized(historyBuffer) {
                    if (historyBuffer.size >= MAX_HISTORY_POINTS) {
                        historyBuffer.removeFirst()
                    }
                    historyBuffer.addLast(
                        SignalSample(
                            timestampMs = sampleTime,
                            rawRssiDbm = raw,
                            smoothedRssiDbm = smoothed
                        )
                    )
                }
            }

            current.azimuthDegrees?.let { heading ->
                val binIndex = RfSignalMath.azimuthToPolarBin(
                    azimuthDegrees = heading,
                    binCount = TrackingSessionState.POLAR_BIN_COUNT
                )
                synchronized(polarBins) {
                    val prev = polarBins[binIndex]
                    polarBins[binIndex] = if (prev == null) {
                        newEffective
                    } else {
                        prev + 0.45f * (newEffective - prev)
                    }
                }
            }
        } else {
            smoothedRssi = null
        }

        val beepParams = computeCurrentBeepParams(newEffective, current.thresholdDbm)
        val historySnapshot = synchronized(historyBuffer) { historyBuffer.toList() }
        val polarSnapshot = synchronized(polarBins) { polarBins.toList() }

        _sessionState.update { state ->
            state.copy(
                environment = env,
                currentRawRssiDbm = newRaw,
                currentSmoothedRssiDbm = newSmoothed,
                effectiveRssiDbm = newEffective,
                proximityPercent = newEffective?.let { RfSignalMath.proximityPercent(it) } ?: 0,
                proximityTier = newEffective?.let { RfSignalMath.classifyProximity(it) }
                    ?: ProximityTier.WEAK,
                activeSourceLabel = resolution.label,
                activeSourceDetail = resolution.detail,
                signalHistory = historySnapshot,
                polarBinsDbm = polarSnapshot,
                mediaVolumePercent = volumePercent,
                beepParams = beepParams
            )
        }
        syncAudioState()
    }

    private fun readMediaVolumePercent(): Int {
        val am = audioManager ?: return 100
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((current * 100f) / max).roundToInt().coerceIn(0, 100)
    }

    private fun resolveTargetSignal(
        target: TrackingTarget,
        env: WifiEnvironmentState
    ): TargetResolution = when (target) {
        is TrackingTarget.ConnectedNetwork -> {
            val connected = env.connectedWifi
            if (connected != null) {
                val chLabel = if (connected.channel > 0) "Ch ${connected.channel}" else "Ch --"
                TargetResolution(
                    rssiDbm = connected.rssiDbm,
                    label = connected.ssid,
                    detail = "${connected.band.label} • $chLabel (${connected.frequencyMhz} MHz) • ${connected.bssid}"
                )
            } else {
                TargetResolution(
                    rssiDbm = null,
                    label = "Rede conectada",
                    detail = "Nenhum Wi-Fi conectado no momento"
                )
            }
        }
        is TrackingTarget.SpecificAp -> {
            val ap = env.nearbyAps.firstOrNull { it.bssid.equals(target.bssid, ignoreCase = true) }
            if (ap != null) {
                val chLabel = if (ap.channel > 0) "Ch ${ap.channel}" else "Ch --"
                TargetResolution(
                    rssiDbm = ap.rssiDbm,
                    label = ap.ssid,
                    detail = "Via Scan • ${ap.band.label} • $chLabel (${ap.frequencyMhz} MHz) • ${ap.bssid}"
                )
            } else {
                TargetResolution(
                    rssiDbm = null,
                    label = target.displaySsid,
                    detail = "AP ${target.bssid} fora do último scan"
                )
            }
        }
    }

    private fun computeCurrentBeepParams(rssiDbm: Float?, thresholdDbm: Int): BeepParams {
        if (rssiDbm == null) {
            return BeepParams(active = false, intervalMs = 0L, frequencyHz = 0f)
        }
        return RfSignalMath.computeBeepParams(rssiDbm, thresholdDbm)
    }

    private data class TargetResolution(
        val rssiDbm: Int?,
        val label: String,
        val detail: String
    )

    companion object {
        const val THRESHOLD_MIN_DBM = -95
        const val THRESHOLD_MAX_DBM = -45
        private const val MAX_HISTORY_POINTS = 60
        private const val MIN_HISTORY_STEP_MS = 250L
    }
}
