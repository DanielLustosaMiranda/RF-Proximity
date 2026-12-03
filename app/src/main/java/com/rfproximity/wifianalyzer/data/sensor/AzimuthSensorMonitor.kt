package com.rfproximity.wifianalyzer.data.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class AzimuthSensorMonitor(context: Context) : SensorEventListener {

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val rotationSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)

    private val _azimuthDegrees = MutableStateFlow<Float?>(null)
    val azimuthDegrees: StateFlow<Float?> = _azimuthDegrees.asStateFlow()

    val isAvailable: Boolean
        get() = rotationSensor != null

    private var isListening = false
    private var smoothedSin = 0.0
    private var smoothedCos = 0.0
    private var hasInitialHeading = false

    private val rotationMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    fun start() {
        if (isListening || rotationSensor == null || sensorManager == null) return
        val registered = sensorManager.registerListener(
            this,
            rotationSensor,
            SensorManager.SENSOR_DELAY_UI
        )
        isListening = registered
        if (!registered) {
            Log.w(TAG, "Failed to register rotation sensor listener")
        }
    }

    fun stop() {
        if (!isListening) return
        sensorManager?.unregisterListener(this)
        isListening = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR &&
            event.sensor.type != Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR
        ) {
            return
        }

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientationAngles)

        val rawRad = orientationAngles[0].toDouble()
        val sinVal = sin(rawRad)
        val cosVal = cos(rawRad)

        if (!hasInitialHeading) {
            smoothedSin = sinVal
            smoothedCos = cosVal
            hasInitialHeading = true
        } else {
            // Circular EMA avoids wrap-around jumps across 0°/360°.
            smoothedSin += HEADING_EMA_ALPHA * (sinVal - smoothedSin)
            smoothedCos += HEADING_EMA_ALPHA * (cosVal - smoothedCos)
        }

        val deg = ((atan2(smoothedSin, smoothedCos) * 180.0 / PI) + 360.0) % 360.0
        _azimuthDegrees.value = deg.toFloat()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val TAG = "RfAzimuthSensor"
        private const val HEADING_EMA_ALPHA = 0.25
    }
}
