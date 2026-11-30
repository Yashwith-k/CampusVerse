package com.example.campusverse

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState

@Composable
fun CampusMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    val storage = remember { RouteStorage(context.applicationContext) }
    val routes = remember { storage.getRoutes() }

    val campusLocation = LatLng(12.9664529, 77.7118126)

    var selectedRoute by remember { mutableStateOf<SavedRoute?>(null) }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(campusLocation, 17f)
    }

    LaunchedEffect(selectedRoute) {
        selectedRoute?.points?.let { pts ->
            if (pts.isNotEmpty()) {
                val mid = pts[pts.size / 2]
                cameraPositionState.position =
                    CameraPosition.fromLatLngZoom(LatLng(mid.latitude, mid.longitude), 18f)
            }
        }
    }

    ScreenScaffold(
        title = "Campus Map",
        subtitle = if (routes.isEmpty()) "No routes recorded yet" else "Pick a route to show it on the map",
        onBack = onBack,
        scroll = false
    ) {
        if (routes.isNotEmpty()) {
            DropdownField(
                label = "Route",
                placeholder = "Select a route",
                selected = selectedRoute?.let {
                    DropdownOption(
                        key = it.id.toString(),
                        title = it.name,
                        subtitle = "${it.startPoint} → ${it.destination}"
                    )
                },
                options = routes.map {
                    DropdownOption(
                        key = it.id.toString(),
                        title = it.name,
                        subtitle = "${it.startPoint} → ${it.destination}"
                    )
                },
                onSelect = { option ->
                    selectedRoute = routes.firstOrNull { it.id.toString() == option.key }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
            )
        }

        GoogleMap(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            cameraPositionState = cameraPositionState
        ) {
            selectedRoute?.let { route ->
                val points = route.points.map { LatLng(it.latitude, it.longitude) }

                if (points.isNotEmpty()) {
                    Polyline(
                        points = points,
                        color = Color(0xFF2457D6),
                        width = 10f
                    )
                    Marker(
                        state = MarkerState(position = points.first()),
                        title = "Start: ${route.startPoint}"
                    )
                    Marker(
                        state = MarkerState(position = points.last()),
                        title = "Destination: ${route.destination}"
                    )
                }
            }
        }
    }
}
