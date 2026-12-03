package com.rfproximity.wifianalyzer.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import kotlinx.coroutines.flow.StateFlow

class MainViewModel(
    private val coordinator: RfTrackingCoordinator
) : ViewModel() {

    val uiState: StateFlow<TrackingSessionState> = coordinator.sessionState

    fun onUiStarted() = coordinator.onUiStarted()

    fun onUiStopped() = coordinator.onUiStopped()

    fun onPermissionsChanged() = coordinator.onPermissionsChanged()

    fun triggerManualScan() = coordinator.triggerManualScan()

    fun setBeepEnabled(enabled: Boolean) = coordinator.setBeepEnabled(enabled)

    fun playTestBeep() = coordinator.playTestBeep()

    fun clearPolarDiagram() = coordinator.clearPolarDiagram()

    fun toggleReadingPaused() = coordinator.toggleReadingPaused()

    fun setThresholdDbm(thresholdDbm: Int) = coordinator.setThresholdDbm(thresholdDbm)

    fun setUseEmaSmoothing(useEma: Boolean) = coordinator.setUseEmaSmoothing(useEma)

    fun setBandFilter(band: WifiBand?) = coordinator.setBandFilter(band)

    fun setSpectrumBand(band: WifiBand) = coordinator.setSpectrumBand(band)

    fun selectTarget(target: TrackingTarget) = coordinator.selectTarget(target)

    fun setRunInBackground(enabled: Boolean) = coordinator.setRunInBackground(enabled)

    class Factory(
        private val coordinator: RfTrackingCoordinator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MainViewModel::class.java)) {
                "Unsupported ViewModel class: ${modelClass.name}"
            }
            return MainViewModel(coordinator) as T
        }
    }
}
