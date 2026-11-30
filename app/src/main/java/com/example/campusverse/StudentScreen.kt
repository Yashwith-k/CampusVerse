package com.example.campusverse

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.campusverse.ui.theme.Amber
import com.example.campusverse.ui.theme.InkMuted
import com.example.campusverse.ui.theme.Teal
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Key of the pinned first option in the starting-point dropdown. */
private const val CURRENT_LOCATION_KEY = "__current_location__"

/** Beyond this, warn that the student is far from every saved junction. */
private const val FAR_FROM_JUNCTION_M = 100.0

@Composable
fun StudentScreen(
    onBack: () -> Unit,
    onStartARNavigation: (RoutePathResult) -> Unit
) {
    val context = LocalContext.current

    val storage = remember { RouteStorage(context.applicationContext) }
    val manager = remember { NavigationManager(storage) }
    val locationTracker = remember { StudentLocationTracker(context.applicationContext) }
    val locationState = locationTracker.state.collectAsState().value

    val routes = remember { storage.getRoutes() }

    var startKey by remember { mutableStateOf(CURRENT_LOCATION_KEY) }
    var selectedDestination by remember { mutableStateOf<String?>(null) }
    var shortestPath by remember { mutableStateOf<RoutePathResult?>(null) }
    var searchedWithoutResult by remember { mutableStateOf(false) }

    var locationPermissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(
                        context, Manifest.permission.ACCESS_COARSE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        locationPermissionGranted =
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationPermissionGranted) locationTracker.start()
    }

    fun requestLocationPermission() {
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    // Start finding the student's location as soon as the screen opens.
    LaunchedEffect(Unit) {
        if (locationPermissionGranted) locationTracker.start() else requestLocationPermission()
    }
    DisposableEffect(locationTracker) {
        onDispose { locationTracker.stop() }
    }

    val startPoints = remember(routes) {
        routes.map { it.startPoint.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }
    val destinations = remember(routes) {
        routes.map { it.destination.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }

    // Saved junction closest to where the student is standing.
    val nearest = remember(locationState.latitude, locationState.longitude, routes) {
        val lat = locationState.latitude
        val lon = locationState.longitude
        if (lat != null && lon != null) manager.nearestJunction(lat, lon) else null
    }

    val usingCurrent = startKey == CURRENT_LOCATION_KEY
    val startName: String? = if (usingCurrent) nearest?.first else startKey

    val currentSubtitle = when {
        !locationPermissionGranted -> "Tap to allow location access"
        routes.isEmpty() -> "No routes have been recorded yet"
        locationState.latitude == null -> "Finding your location…"
        nearest != null -> "Near ${nearest.first} · ${nearest.second.roundToInt()} m away"
        else -> "Location found"
    }

    val startOptions = remember(startPoints, currentSubtitle) {
        listOf(
            DropdownOption(
                key = CURRENT_LOCATION_KEY,
                title = "Current location",
                subtitle = currentSubtitle,
                leading = "📍"
            )
        ) + startPoints.map { DropdownOption(key = it, title = it) }
    }
    val selectedStartOption = startOptions.firstOrNull { it.key == startKey }

    val destinationOptions = remember(destinations) {
        destinations.map { DropdownOption(key = it, title = it, leading = "🏁") }
    }
    val selectedDestinationOption = destinationOptions.firstOrNull { it.key == selectedDestination }

    val canSearch = startName != null &&
            selectedDestination != null &&
            !startName.equals(selectedDestination, ignoreCase = true)

    ScreenScaffold(
        title = "AR Navigation",
        subtitle = "Choose where you are and where you're going",
        onBack = onBack
    ) {

        if (routes.isEmpty()) {
            EmptyState(
                emoji = "🧭",
                title = "No routes available",
                message = "An admin needs to record campus routes before navigation can start."
            )
            return@ScreenScaffold
        }

        CVCard {
            DropdownField(
                label = "Starting point",
                placeholder = "Select starting point",
                selected = selectedStartOption,
                options = startOptions,
                onSelect = { option ->
                    startKey = option.key
                    shortestPath = null
                    searchedWithoutResult = false
                    if (option.key == CURRENT_LOCATION_KEY && !locationPermissionGranted) {
                        requestLocationPermission()
                    }
                }
            )

            DropdownField(
                label = "Destination",
                placeholder = "Select destination",
                selected = selectedDestinationOption,
                options = destinationOptions,
                onSelect = { option ->
                    selectedDestination = option.key
                    shortestPath = null
                    searchedWithoutResult = false
                }
            )

            if (usingCurrent && nearest != null && nearest.second > FAR_FROM_JUNCTION_M) {
                Text(
                    "You're about ${nearest.second.roundToInt()} m from the nearest saved " +
                            "junction (${nearest.first}). Walk there first for best AR guidance.",
                    color = Amber,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (startName != null && selectedDestination != null && !canSearch) {
                Text(
                    "You're already at ${selectedDestination}. Pick a different destination.",
                    color = InkMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            PrimaryButton(
                text = "Find Shortest Route",
                enabled = canSearch,
                onClick = {
                    val start = startName
                    val end = selectedDestination
                    if (start != null && end != null) {
                        val result = manager.calculateShortestRoute(start, end)
                        shortestPath = result
                        searchedWithoutResult = result == null
                    }
                }
            )
        }

        if (searchedWithoutResult) {
            CVCard {
                Text(
                    "No connected route found between ${startName ?: "your location"} " +
                            "and ${selectedDestination ?: "the destination"}.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        shortestPath?.let { result ->
            val minutes = ceil(result.totalDistance / 78.0).toInt().coerceAtLeast(1)

            SectionLabel("Your route")

            CVCard {
                Text(
                    text = if (usingCurrent && startName != null) {
                        "From $startName (nearest to you) to ${selectedDestination ?: "destination"}"
                    } else {
                        "${startName ?: "Start"} to ${selectedDestination ?: "destination"}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatTile("%.0f m".format(result.totalDistance), "Distance", Modifier.weight(1f))
                    StatTile("~$minutes min", "Walking", Modifier.weight(1f))
                    StatTile("${result.routeNames.size}", if (result.routeNames.size == 1) "Segment" else "Segments", Modifier.weight(1f))
                }

                if (result.routeNames.isNotEmpty()) {
                    Text(
                        "Via " + result.routeNames.joinToString(" → "),
                        color = InkMuted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                PrimaryButton(
                    text = "Start AR Navigation",
                    color = Teal,
                    onClick = { onStartARNavigation(result) }
                )

                val routeCoordinates = remember(result.points) {
                    result.points.map { LatLng(it.latitude, it.longitude) }
                }

                if (routeCoordinates.size >= 2) {
                    val cameraPositionState = rememberCameraPositionState()

                    LaunchedEffect(routeCoordinates) {
                        cameraPositionState.position = CameraPosition.fromLatLngZoom(
                            routeCoordinates[routeCoordinates.size / 2], 17f
                        )
                    }

                    GoogleMap(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(16.dp)),
                        cameraPositionState = cameraPositionState
                    ) {
                        Polyline(
                            points = routeCoordinates,
                            color = Color(0xFF1976D2),
                            width = 10f
                        )
                        Marker(
                            state = rememberUpdatedMarkerState(position = routeCoordinates.first()),
                            title = "Starting Point"
                        )
                        Marker(
                            state = rememberUpdatedMarkerState(position = routeCoordinates.last()),
                            title = selectedDestination ?: "Destination"
                        )
                    }
                }
            }
        }
    }
}
