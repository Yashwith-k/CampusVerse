
package com.example.campusverse

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StudentLocationState(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracy: Float? = null,
    val status: String = "Waiting for location"
)

class StudentLocationTracker(context: Context) {

    private val client =
        LocationServices.getFusedLocationProviderClient(context)

    private val _state = MutableStateFlow(StudentLocationState())
    val state = _state.asStateFlow()

    private val request =
        LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            2000L
        )
            .setMinUpdateDistanceMeters(2f)
            .build()

    private val callback = object : LocationCallback() {

        override fun onLocationResult(result: LocationResult) {

            val location = result.lastLocation ?: return

            _state.value = StudentLocationState(
                latitude = location.latitude,
                longitude = location.longitude,
                accuracy = location.accuracy,
                status = "Location available"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {

        _state.value = StudentLocationState(
            status = "Finding your location..."
        )

        client.requestLocationUpdates(
            request,
            callback,
            Looper.getMainLooper()
        )
    }

    fun stop() {
        client.removeLocationUpdates(callback)
    }
}
