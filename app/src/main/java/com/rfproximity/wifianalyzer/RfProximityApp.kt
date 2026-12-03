package com.rfproximity.wifianalyzer

import android.app.Application
import com.rfproximity.wifianalyzer.audio.ProximityBeepEngine
import com.rfproximity.wifianalyzer.data.sensor.AzimuthSensorMonitor
import com.rfproximity.wifianalyzer.data.wifi.WifiMonitorRepository
import com.rfproximity.wifianalyzer.ui.RfTrackingCoordinator

class AppContainer(application: Application) {
    val wifiRepository: WifiMonitorRepository = WifiMonitorRepository(application)
    val azimuthSensor: AzimuthSensorMonitor = AzimuthSensorMonitor(application)
    val beepEngine: ProximityBeepEngine = ProximityBeepEngine()
    val trackingCoordinator: RfTrackingCoordinator = RfTrackingCoordinator(
        appContext = application,
        wifiRepository = wifiRepository,
        azimuthSensor = azimuthSensor,
        beepEngine = beepEngine
    )
}

class RfProximityApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTerminate() {
        container.trackingCoordinator.release()
        super.onTerminate()
    }
}
