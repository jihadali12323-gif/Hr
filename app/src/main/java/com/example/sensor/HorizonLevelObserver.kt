package com.example.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

data class HorizonSample(
    val cardinalRollDegrees: Float,
    val continuousRollDegrees: Float,
)

class HorizonLevelObserver(context: Context) {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val gravityOrAccel: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    val isAvailable: Boolean
        get() = gravityOrAccel != null

    fun horizonFlow(): Flow<HorizonSample> = callbackFlow {
        val sensor = gravityOrAccel
        if (sensorManager == null || sensor == null) {
            trySend(HorizonSample(0f, 0f))
            close()
            return@callbackFlow
        }

        var smoothedCardinal = 0f
        var smoothedContinuous = 0f
        var initialized = false
        val alphaCardinal = 0.18f
        val alphaContinuous = 0.26f

        val listener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val ax = event.values[0]
                    val ay = event.values[1]
                    val rawDeg = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()

                    // Cardinal [-45, 45] roll for crosshair level indicator
                    val cardinal =
                        when {
                            rawDeg > 135f -> rawDeg - 180f
                            rawDeg < -135f -> rawDeg + 180f
                            rawDeg > 45f -> rawDeg - 90f
                            rawDeg < -45f -> rawDeg + 90f
                            else -> rawDeg
                        }

                    if (!initialized) {
                        smoothedCardinal = cardinal
                        smoothedContinuous = rawDeg
                        initialized = true
                    } else {
                        smoothedCardinal += alphaCardinal * (cardinal - smoothedCardinal)
                        // Shortest-path angular unwrap across +-180 degrees for S26 Horizon Lock
                        var delta = rawDeg - smoothedContinuous
                        while (delta > 180f) delta -= 360f
                        while (delta < -180f) delta += 360f
                        smoothedContinuous += alphaContinuous * delta
                    }

                    trySend(
                        HorizonSample(
                            cardinalRollDegrees = smoothedCardinal,
                            continuousRollDegrees = smoothedContinuous,
                        )
                    )
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }

        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        awaitClose { sensorManager.unregisterListener(listener) }
    }
}
