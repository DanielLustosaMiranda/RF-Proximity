package com.rfproximity.wifianalyzer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rfproximity.wifianalyzer.data.wifi.WifiMonitorRepository
import com.rfproximity.wifianalyzer.ui.MainViewModel
import com.rfproximity.wifianalyzer.ui.RfProximityScreen
import com.rfproximity.wifianalyzer.ui.theme.RfProximityTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        val app = application as RfProximityApp
        MainViewModel.Factory(app.container.trackingCoordinator)
    }

    private val wifiPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.onPermissionsChanged()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        // Start foreground tracking regardless of notification grant; Android falls back gracefully if denied.
        viewModel.setRunInBackground(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC

        if ((application as RfProximityApp).container.wifiRepository.missingPermissions().isNotEmpty()) {
            wifiPermissionLauncher.launch(WifiMonitorRepository.requiredWifiPermissions())
        }

        setContent {
            RfProximityTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> viewModel.onUiStarted()
                            Lifecycle.Event.ON_STOP -> viewModel.onUiStopped()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                RfProximityScreen(
                    state = uiState,
                    onRequestPermissions = {
                        wifiPermissionLauncher.launch(WifiMonitorRepository.requiredWifiPermissions())
                    },
                    onOpenAppSettings = {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                        )
                    },
                    onOpenWifiSettings = {
                        startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                    },
                    onOpenLocationSettings = {
                        startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    },
                    onScanNow = { viewModel.triggerManualScan() },
                    onToggleBeep = { enabled -> viewModel.setBeepEnabled(enabled) },
                    onTestBeep = { viewModel.playTestBeep() },
                    onClearPolar = { viewModel.clearPolarDiagram() },
                    onTogglePause = { viewModel.toggleReadingPaused() },
                    onThresholdChanged = { threshold -> viewModel.setThresholdDbm(threshold) },
                    onToggleSmoothing = { enabled -> viewModel.setUseEmaSmoothing(enabled) },
                    onToggleBackground = { enabled -> handleBackgroundToggle(enabled) },
                    onSelectBand = { band -> viewModel.setBandFilter(band) },
                    onSelectSpectrumBand = { band -> viewModel.setSpectrumBand(band) },
                    onSelectTarget = { target -> viewModel.selectTarget(target) }
                )
            }
        }
    }

    private fun handleBackgroundToggle(enabled: Boolean) {
        if (!enabled) {
            viewModel.setRunInBackground(false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        viewModel.setRunInBackground(true)
    }
}
