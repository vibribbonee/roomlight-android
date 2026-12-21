package dev.vibribbonee.roomlight

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/** Reports the light in lux. A foldable has a sensor per screen and one may be folded away, so there the brightest counts. */
class LightMeter(context: Context, private val onLight: (Float) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val readings = mutableMapOf<Sensor, Float>()

    fun start() {
        readings.clear()
        for (sensor in sensors(manager)) manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() = manager.unregisterListener(this)

    override fun onSensorChanged(event: SensorEvent) {
        readings[event.sensor] = event.values[0]
        onLight(readings.values.max())
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    companion object {
        private fun sensors(manager: SensorManager): List<Sensor> {
            val foldable = manager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE) != null
            return if (foldable) manager.getSensorList(Sensor.TYPE_LIGHT)
            else listOfNotNull(manager.getDefaultSensor(Sensor.TYPE_LIGHT))
        }

        fun available(context: Context) = sensors(context.getSystemService(SensorManager::class.java)).isNotEmpty()
    }
}
