package com.example.campusverse

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.campusverse.ui.theme.Amber
import com.example.campusverse.ui.theme.Brand
import com.example.campusverse.ui.theme.Danger
import com.example.campusverse.ui.theme.InkMuted
import com.example.campusverse.ui.theme.Teal

@Composable
fun RouteRecorderScreen(onBack: () -> Unit) {

    val context = LocalContext.current

    val tracker = remember { LocationTracker(context.applicationContext) }
    val gpsState = tracker.state.collectAsState().value

    var routeName by remember { mutableStateOf("") }
    var startPoint by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var stoppedPoints by remember { mutableStateOf<List<GPSPoint>>(emptyList()) }
    var routeSaved by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted =
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                    permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) tracker.start()
    }

    DisposableEffect(tracker) {
        onDispose { tracker.stop() }
    }

    val recording = gpsState.status == "Recording"
    val paused = gpsState.status == "Paused"
    val stopped = gpsState.status == "Stopped"

    val statusColor = when {
        recording -> Teal
        paused -> Amber
        stopped -> Brand
        else -> InkMuted
    }

    val namesValid = routeName.isNotBlank() &&
            startPoint.isNotBlank() &&
            destination.isNotBlank() &&
            !startPoint.trim().equals(destination.trim(), ignoreCase = true)

    ScreenScaffold(
        title = "Route Recorder",
        subtitle = "Admin tool · record a walking route",
        onBack = onBack
    ) {

        SectionLabel("Route details")

        CVCard {
            OutlinedTextField(
                value = routeName,
                onValueChange = { routeName = it },
                label = { Text("Route name") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = startPoint,
                onValueChange = { startPoint = it },
                label = { Text("Starting junction") },
                placeholder = { Text("Example: Main Gate") },
                supportingText = {
                    Text("Use the same name whenever you record from this place.")
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = destination,
                onValueChange = { destination = it },
                label = { Text("Ending junction") },
                placeholder = { Text("Example: Canteen") },
                supportingText = {
                    val same = startPoint.isNotBlank() &&
                            startPoint.trim().equals(destination.trim(), ignoreCase = true)
                    Text(
                        if (same) "Start and end must be different."
                        else "This name can become the start of your next route."
                    )
                },
                isError = startPoint.isNotBlank() &&
                        startPoint.trim().equals(destination.trim(), ignoreCase = true),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
        }

        SectionLabel("Live GPS")

        CVCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusChip(gpsState.status, statusColor)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    value = "%.1f m".format(gpsState.distance),
                    caption = "Distance",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = "${gpsState.pointCount}",
                    caption = "GPS points",
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    value = gpsState.accuracy?.let { "%.0f m".format(it) } ?: "--",
                    caption = "Accuracy",
                    modifier = Modifier.weight(1f)
                )
            }

            InfoRow("Latitude", gpsState.latitude?.let { "%.6f".format(it) } ?: "--")
            InfoRow("Longitude", gpsState.longitude?.let { "%.6f".format(it) } ?: "--")
        }

        SectionLabel("Controls")

        PrimaryButton(
            text = if (recording || paused) "Recording…" else "Start Recording",
            enabled = namesValid && !recording && !paused,
            color = Teal,
            onClick = {
                val fineGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                val coarseGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED

                if (fineGranted || coarseGranted) {
                    tracker.start()
                } else {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }
        )

        if (!namesValid && !recording && !paused) {
            Text(
                "Fill in the route name and two different junctions to begin.",
                color = InkMuted,
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (paused) {
                SecondaryButton(
                    text = "Resume",
                    onClick = { tracker.resume() },
                    color = Teal,
                    modifier = Modifier.weight(1f)
                )
            } else {
                SecondaryButton(
                    text = "Pause",
                    onClick = { tracker.pause() },
                    enabled = recording,
                    color = Amber,
                    modifier = Modifier.weight(1f)
                )
            }

            SecondaryButton(
                text = "Stop",
                onClick = {
                    stoppedPoints = tracker.stop()
                    routeSaved = false
                },
                enabled = recording || paused,
                color = Danger,
                modifier = Modifier.weight(1f)
            )
        }

        if (stopped && stoppedPoints.isNotEmpty()) {
            CVCard {
                Text(
                    "Recording stopped · ${stoppedPoints.size} points captured",
                    color = Teal
                )
                PrimaryButton(
                    text = if (routeSaved) "Route Saved ✓" else "Save Route",
                    enabled = !routeSaved,
                    onClick = {
                        val storage = RouteStorage(context)

                        storage.saveRoute(
                            SavedRoute(
                                id = System.currentTimeMillis(),
                                name = routeName,
                                startPoint = startPoint,
                                destination = destination,
                                distance = gpsState.distance,
                                createdAt = System.currentTimeMillis(),
                                points = stoppedPoints
                            )
                        )
                        routeSaved = true
                    }
                )
            }
        }
    }
}
