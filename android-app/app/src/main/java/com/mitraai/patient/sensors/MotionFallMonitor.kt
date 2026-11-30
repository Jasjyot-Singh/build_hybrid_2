package com.mitraai.patient.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/**
 * Monitors phone Accelerometer + Gyroscope continuously when enabled to detect falls
 * and trigger SOP_01_FALL_IMPACT wellbeing verification ("Are you okay?").
 */
class MotionFallMonitor(
    context: Context,
    private val onPossibleFallDetected: (peakG: Double, angularVelocity: Double) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var latestGyroMag = 0.0
    private var lastTriggerMs = 0L
    private var isStarted = false

    fun start() {
        if (isStarted) return
        accelSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        gyroSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        isStarted = true
    }

    fun stop() {
        if (!isStarted) return
        sensorManager?.unregisterListener(this)
        isStarted = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GYROSCOPE -> {
                val wx = event.values[0].toDouble()
                val wy = event.values[1].toDouble()
                val wz = event.values[2].toDouble()
                latestGyroMag = sqrt(wx * wx + wy * wy + wz * wz)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0].toDouble()
                val ay = event.values[1].toDouble()
                val az = event.values[2].toDouble()
                val gForce = sqrt(ax * ax + ay * ay + az * az) / SensorManager.GRAVITY_EARTH
                val now = System.currentTimeMillis()
                // Fall threshold: > 2.8G with gyro rotation OR > 3.5G direct impact
                if ((gForce >= 3.5 || (gForce >= 2.8 && latestGyroMag >= 3.0)) && (now - lastTriggerMs > 12_000L)) {
                    lastTriggerMs = now
                    onPossibleFallDetected(gForce, latestGyroMag)
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

