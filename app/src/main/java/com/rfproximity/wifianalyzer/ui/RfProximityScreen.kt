package com.rfproximity.wifianalyzer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rfproximity.wifianalyzer.domain.model.TrackingTarget
import com.rfproximity.wifianalyzer.domain.model.WifiApInfo
import com.rfproximity.wifianalyzer.domain.model.WifiBand
import com.rfproximity.wifianalyzer.ui.components.BandFilterRow
import com.rfproximity.wifianalyzer.ui.components.BeepControlPanel
import com.rfproximity.wifianalyzer.ui.components.ChannelSpectrumCard
import com.rfproximity.wifianalyzer.ui.components.ErrorBanner
import com.rfproximity.wifianalyzer.ui.components.NearbyApCard
import com.rfproximity.wifianalyzer.ui.components.PermissionBannerCard
import com.rfproximity.wifianalyzer.ui.components.RfPolarDiagramCard
import com.rfproximity.wifianalyzer.ui.components.RssiHistoryChart
import com.rfproximity.wifianalyzer.ui.components.SignalMeterCard
import com.rfproximity.wifianalyzer.ui.components.SystemRequirementBanner
import com.rfproximity.wifianalyzer.ui.components.ThrottleStatusBanner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RfProximityScreen(
    state: TrackingSessionState,
    onRequestPermissions: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenWifiSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onScanNow: () -> Unit,
    onToggleBeep: (Boolean) -> Unit,
    onTestBeep: () -> Unit,
    onClearPolar: () -> Unit,
    onTogglePause: () -> Unit,
    onThresholdChanged: (Int) -> Unit,
    onToggleSmoothing: (Boolean) -> Unit,
    onToggleBackground: (Boolean) -> Unit,
    onSelectBand: (WifiBand?) -> Unit,
    onSelectSpectrumBand: (WifiBand) -> Unit,
    onSelectTarget: (TrackingTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val env = state.environment
    val filteredAps: List<WifiApInfo> = if (state.bandFilter == null) {
        env.nearbyAps
    } else {
        env.nearbyAps.filter { it.band == state.bandFilter }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "RF Proximity",
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onScanNow,
                        enabled = env.hasRequiredPermissions && !env.throttleState.isScanning
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Escanear redes Wi-Fi"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!env.hasRequiredPermissions) {
                item(key = "permissions") {
                    PermissionBannerCard(
                        missingPermissions = env.missingPermissions,
                        onRequestPermissions = onRequestPermissions,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }

            if (env.hasRequiredPermissions && (!env.isWifiEnabled || !env.isLocationEnabled)) {
                item(key = "sys_req") {
                    SystemRequirementBanner(
                        isWifiEnabled = env.isWifiEnabled,
                        isLocationEnabled = env.isLocationEnabled,
                        onOpenWifiSettings = onOpenWifiSettings,
                        onOpenLocationSettings = onOpenLocationSettings
                    )
                }
            }

            env.lastError?.let { errorMsg ->
                item(key = "error") {
                    ErrorBanner(message = errorMsg)
                }
            }

            item(key = "meter") {
                SignalMeterCard(
                    state = state,
                    onSwitchToConnected = {
                        onSelectTarget(TrackingTarget.ConnectedNetwork)
                    }
                )
            }

            item(key = "chart") {
                RssiHistoryChart(
                    samples = state.signalHistory,
                    thresholdDbm = state.thresholdDbm,
                    showRawOverlay = state.useEmaSmoothing
                )
            }

            item(key = "polar") {
                RfPolarDiagramCard(
                    polarBinsDbm = state.polarBinsDbm,
                    azimuthDegrees = state.azimuthDegrees,
                    effectiveRssiDbm = state.effectiveRssiDbm,
                    thresholdDbm = state.thresholdDbm,
                    isSensorAvailable = state.isOrientationSensorAvailable,
                    onClearPolar = onClearPolar
                )
            }

            item(key = "controls") {
                BeepControlPanel(
                    isBeepEnabled = state.isBeepEnabled,
                    isReadingPaused = state.isReadingPaused,
                    thresholdDbm = state.thresholdDbm,
                    useEmaSmoothing = state.useEmaSmoothing,
                    runInBackground = state.runInBackground,
                    mediaVolumePercent = state.mediaVolumePercent,
                    onToggleBeep = onToggleBeep,
                    onTestBeep = onTestBeep,
                    onTogglePause = onTogglePause,
                    onThresholdChanged = onThresholdChanged,
                    onToggleSmoothing = onToggleSmoothing,
                    onToggleBackground = onToggleBackground
                )
            }

            item(key = "ap_header") {
                Text(
                    text = "Analisador de Redes Próximas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            item(key = "spectrum") {
                ChannelSpectrumCard(
                    allAps = env.nearbyAps,
                    selectedBand = state.spectrumBand,
                    target = state.target,
                    onSelectBand = onSelectSpectrumBand
                )
            }

            item(key = "throttle") {
                ThrottleStatusBanner(
                    throttle = env.throttleState,
                    onScanNow = onScanNow
                )
            }

            item(key = "band_filter") {
                BandFilterRow(
                    selectedBand = state.bandFilter,
                    totalCount = env.nearbyAps.size,
                    onSelectBand = onSelectBand
                )
            }

            if (filteredAps.isEmpty()) {
                item(key = "empty_aps") {
                    Text(
                        text = when {
                            !env.hasRequiredPermissions -> "Conceda as permissões para listar redes próximas."
                            !env.isWifiEnabled -> "Ative o Wi-Fi para escanear redes próximas."
                            !env.isLocationEnabled -> "Ative a Localização do sistema para liberar os resultados de scan."
                            env.throttleState.isScanning -> "Buscando pontos de acesso próximos..."
                            else -> "Nenhum ponto de acesso encontrado neste filtro."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    )
                }
            } else {
                items(
                    items = filteredAps,
                    key = { it.bssid }
                ) { ap ->
                    NearbyApCard(
                        ap = ap,
                        target = state.target,
                        onSelectAp = { clicked ->
                            val alreadySelected = state.target is TrackingTarget.SpecificAp &&
                                state.target.bssid.equals(clicked.bssid, ignoreCase = true)
                            if (alreadySelected) {
                                onSelectTarget(TrackingTarget.ConnectedNetwork)
                            } else {
                                onSelectTarget(
                                    TrackingTarget.SpecificAp(
                                        bssid = clicked.bssid,
                                        displaySsid = clicked.ssid
                                    )
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}
