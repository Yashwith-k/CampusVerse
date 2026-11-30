
package com.example.campusverse

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GPSPoint(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val timestamp: Long
)

data class GPSState(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Float? = null,
    val distance: Float = 0f,
    val pointCount: Int = 0,
    val status: String = "Not recording"
)

class LocationTracker(context: Context) {

    private val client =
        LocationServices.getFusedLocationProviderClient(context)

    private val points = mutableListOf<GPSPoint>()

    private val _state = MutableStateFlow(GPSState())
    val state = _state.asStateFlow()

    private var recording = false

    private val request =
        LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000L
        )
            .setMinUpdateDistanceMeters(3f)
            .build()

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (!recording) return

            val location = result.lastLocation ?: return

            if (!location.hasAccuracy() || location.accuracy > 8f) return

            val previous = points.lastOrNull()

            if (previous != null) {
                val oldLocation = Location("previous").apply {
                    latitude = previous.latitude
                    longitude = previous.longitude
                }

                val distance = oldLocation.distanceTo(location)

                val timeDifference =
                    (location.time - previous.timestamp) / 1000f

// Ignore duplicate or very small movements
                if (distance < 3f) return

// Reject unrealistic walking-speed GPS jumps
                if (timeDifference > 0f) {
                    val speed = distance / timeDifference

                    if (speed > 4f) return
                }

                _state.value = _state.value.copy(
                    distance = _state.value.distance + distance
                )
            }

            points.add(
                GPSPoint(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracy = location.accuracy,
                    timestamp = location.time
                )
            )

            _state.value = _state.value.copy(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                pointCount = points.size,
                status = "Recording"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        points.clear()
        recording = true
        _state.value = GPSState(status = "Waiting for GPS")

        client.requestLocationUpdates(
            request,
            callback,
            Looper.getMainLooper()
        )
    }

    fun pause() {
        recording = false
        _state.value = _state.value.copy(status = "Paused")
    }

    fun resume() {
        recording = true
        _state.value = _state.value.copy(status = "Recording")
    }

    fun stop(): List<GPSPoint> {
        recording = false
        client.removeLocationUpdates(callback)

        _state.value = _state.value.copy(
            status = "Stopped"
        )

        return points.toList()
    }
}
