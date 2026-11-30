package com.example.campusverse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.unit.dp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.campusverse.ui.theme.Brand
import com.example.campusverse.ui.theme.Danger
import com.example.campusverse.ui.theme.InkMuted
import com.example.campusverse.ui.theme.InkStrong
import com.example.campusverse.ui.theme.Outline
import com.example.campusverse.ui.theme.Violet

@Composable
fun SavedRoutesScreen(onBack: () -> Unit) {

    val context = LocalContext.current
    val storage = remember { RouteStorage(context.applicationContext) }

    var routes by remember { mutableStateOf(storage.getRoutes()) }
    var routeToDelete by remember { mutableStateOf<SavedRoute?>(null) }

    ScreenScaffold(
        title = "Saved Routes",
        subtitle = "${routes.size} route${if (routes.size == 1) "" else "s"} recorded",
        onBack = onBack
    ) {

        if (routes.isEmpty()) {
            EmptyState(
                emoji = "🗺️",
                title = "No routes yet",
                message = "Record your first campus route from the Route Recorder."
            )
        }

        routes.forEach { route ->
            CVCard {
                Text(
                    route.name,
                    color = InkStrong,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(route.startPoint, color = Brand, fontWeight = FontWeight.SemiBold)
                    Text("→", color = InkMuted)
                    Text(route.destination, color = Violet, fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StatTile(
                        value = "%.0f m".format(route.distance),
                        caption = "Distance",
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        value = "${route.points.size}",
                        caption = "GPS points",
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = Outline)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Recorded " + java.text.SimpleDateFormat(
                            "dd MMM yyyy, hh:mm a",
                            java.util.Locale.getDefault()
                        ).format(java.util.Date(route.createdAt)),
                        color = InkMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { routeToDelete = route }) {
                        Text("Delete", color = Danger, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    routeToDelete?.let { route ->
        AlertDialog(
            onDismissRequest = { routeToDelete = null },
            title = { Text("Delete route?") },
            text = { Text("\"${route.name}\" will be removed permanently.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        storage.deleteRoute(route.id)
                        routes = storage.getRoutes()
                        routeToDelete = null
                    }
                ) { Text("Delete", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { routeToDelete = null }) { Text("Cancel") }
            }
        )
    }
}
