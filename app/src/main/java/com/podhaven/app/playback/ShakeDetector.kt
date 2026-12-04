package com.podhaven.app.playback

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/** Fires onShake for a firm shake (two jolts within a second). Only listens while started. */
class ShakeDetector(context: Context, private val onShake: () -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val accel = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var running = false
    private var firstJolt = 0L
    private var lastShake = 0L

    fun start() {
        if (running || accel == null) return
        running = sm!!.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (!running) return
        sm?.unregisterListener(this); running = false
    }

    override fun onSensorChanged(e: SensorEvent) {
        val (x, y, z) = e.values
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (g < 2.2f) return
        val now = System.currentTimeMillis()
        if (now - lastShake < 2_000) return
        if (now - firstJolt in 150..1_000) { lastShake = now; firstJolt = 0; onShake() } else firstJolt = now
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
