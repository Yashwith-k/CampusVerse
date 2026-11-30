package com.example.campusverse

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Where the back camera is pointing, as seen by the compass. */
data class CameraCompass(
    /** True-north bearing of the camera's viewing direction, 0..360. */
    val bearing: Float = 0f,
    /** 1 = looking at the horizon, 0 = straight up or down. */
    val horizontality: Float = 0f,
    /** SensorManager.SENSOR_STATUS_* */
    val accuracy: Int = SensorManager.SENSOR_STATUS_UNRELIABLE,
    val hasReading: Boolean = false
)

class CompassTracker(context: Context) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    private val rotationSensor =
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

    /** Azimuth of the top edge of the phone (magnetic north). Kept for older callers. */
    private val _heading = MutableStateFlow(0f)
    val heading = _heading.asStateFlow()

    /**
     * Direction the back camera faces, corrected to true north and smoothed.
     * Unlike [heading] this stays correct when the phone is held upright,
     * which is how people hold it for AR.
     */
    private val _camera = MutableStateFlow(CameraCompass())
    val camera = _camera.asStateFlow()

    private var declinationDeg = 0f
    private var sinAvg = 0.0
    private var cosAvg = 0.0
    private var hasAvg = false
    private var accuracy = SensorManager.SENSOR_STATUS_UNRELIABLE

    /** Call with a GPS fix so magnetic north can be converted to true north. */
    fun updateLocation(lat: Double, lon: Double, altitudeM: Double = 0.0) {
        declinationDeg = GeomagneticField(
            lat.toFloat(),
            lon.toFloat(),
            altitudeM.toFloat(),
            System.currentTimeMillis()
        ).declination
    }

    fun start() {
        hasAvg = false
        rotationSensor?.let {
            sensorManager.registerListener(
                this,
                it,
                SensorManager.SENSOR_DELAY_GAME
            )
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ROTATION_VECTOR) return

        accuracy = event.accuracy
        val rotationMatrix = FloatArray(9)
        val orientation = FloatArray(3)

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientation)

        val azimuth = Math.toDegrees(orientation[0].toDouble()).toFloat()
        _heading.value = (azimuth + 360f) % 360f

        // Back camera looks along -Z of the device. The matrix maps device
        // axes to world axes (x = east, y = north, z = up), so the viewing
        // direction in the world is minus the third column.
        val lookEast = -rotationMatrix[2].toDouble()
        val lookNorth = -rotationMatrix[5].toDouble()
        val horizontal = hypot(lookEast, lookNorth)

        // Too close to vertical: the heading is meaningless, keep the last one.
        if (horizontal >= 0.35) {
            val bearing = Math.toRadians(
                Math.toDegrees(atan2(lookEast, lookNorth)) + declinationDeg
            )
            if (!hasAvg) {
                sinAvg = sin(bearing)
                cosAvg = cos(bearing)
                hasAvg = true
            } else {
                val a = 0.12
                sinAvg += a * (sin(bearing) - sinAvg)
                cosAvg += a * (cos(bearing) - cosAvg)
            }
        }

        if (hasAvg) {
            val deg = (Math.toDegrees(atan2(sinAvg, cosAvg)) + 360.0) % 360.0
            _camera.value = CameraCompass(
                bearing = deg.toFloat(),
                horizontality = horizontal.toFloat(),
                accuracy = accuracy,
                hasReading = true
            )
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR) {
            this.accuracy = accuracy
        }
    }
}
