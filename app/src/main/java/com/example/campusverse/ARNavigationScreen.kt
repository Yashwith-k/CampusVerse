package com.example.campusverse

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberModelLoader
import kotlin.math.atan2
import kotlin.math.hypot

/** Mutable bookkeeping for the AR frame callback. Not UI state. */
private class FrameLoop {
    var lastUpdateNs = 0L
    var lastFloorScanNs = 0L
    var lostSinceNs = 0L
    var floorPlaneY: Double? = null
}

private const val UPDATE_INTERVAL_NS = 200_000_000L // 5 updates per second
private const val FLOOR_SCAN_INTERVAL_NS = 1_000_000_000L
private const val RESET_AFTER_LOST_NS = 8_000_000_000L

@Composable
fun ARNavigationScreen(
    route: RoutePathResult?,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    val permissions = remember {
        arrayOf(Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION)
    }
    var permissionsGranted by remember {
        mutableStateOf(
            permissions.all {
                ContextCompat.checkSelfPermission(context, it) ==
                        PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsGranted = permissions.all { result[it] == true }
    }
    LaunchedEffect(Unit) {
        if (!permissionsGranted) permissionLauncher.launch(permissions)
    }

    if (!permissionsGranted) {
        PermissionPrompt(
            onGrant = { permissionLauncher.launch(permissions) },
            onBack = onBack
        )
        return
    }

    val locationTracker = remember { StudentLocationTracker(context.applicationContext) }
    val compassTracker = remember { CompassTracker(context.applicationContext) }
    val locationState = locationTracker.state.collectAsState().value

    DisposableEffect(compassTracker) {
        compassTracker.start()
        onDispose { compassTracker.stop() }
    }
    DisposableEffect(locationTracker) {
        locationTracker.start()
        onDispose { locationTracker.stop() }
    }

    // True north differs from magnetic north by a few degrees depending on place.
    val hasLocation = locationState.latitude != null && locationState.longitude != null
    LaunchedEffect(hasLocation) {
        val lat = locationState.latitude
        val lon = locationState.longitude
        if (lat != null && lon != null) compassTracker.updateLocation(lat, lon)
    }

    val engine = remember(route) { ARNavigationEngine(route?.points ?: emptyList()) }
    val loop = remember(engine) { FrameLoop() }
    var nav by remember(engine) { mutableStateOf(ARNavState()) }
    var showDebug by remember { mutableStateOf(false) }

    val sceneEngine = rememberEngine()
    val modelLoader = rememberModelLoader(sceneEngine)

    Box(modifier = Modifier.fillMaxSize()) {

        ARSceneView(
            modifier = Modifier.fillMaxSize(),
            engine = sceneEngine,
            modelLoader = modelLoader,
            // Show the detected-surface dots only until a floor has been found.
            planeRenderer = !nav.floorFound,
            onSessionUpdated = { session, frame ->
                val camera = frame.camera
                val ts = frame.timestamp

                if (camera.trackingState != TrackingState.TRACKING) {
                    if (loop.lostSinceNs == 0L) loop.lostSinceNs = ts
                    if (nav.phase != NavPhase.TRACKING_LOST) {
                        nav = nav.copy(
                            phase = NavPhase.TRACKING_LOST,
                            title = "Tracking lost",
                            detail = "Move your phone slowly and point it at the ground nearby.",
                            symbol = "",
                            arrows = emptyList()
                        )
                    }
                } else if (ts - loop.lastUpdateNs >= UPDATE_INTERVAL_NS) {
                    loop.lastUpdateNs = ts

                    // After a long tracking loss ARCore's world frame may have
                    // moved, so the old GPS/compass alignment can't be trusted.
                    if (loop.lostSinceNs != 0L) {
                        if (ts - loop.lostSinceNs > RESET_AFTER_LOST_NS) engine.reset()
                        loop.lostSinceNs = 0L
                    }

                    val pose = camera.pose

                    if (ts - loop.lastFloorScanNs >= FLOOR_SCAN_INTERVAL_NS) {
                        loop.lastFloorScanNs = ts
                        loop.floorPlaneY = findFloorY(session, pose.ty().toDouble())
                    }

                    // The camera looks along its -Z axis.
                    val zAxis = pose.zAxis
                    val fx = -zAxis[0].toDouble()
                    val fz = -zAxis[2].toDouble()
                    val camAlpha = Math.toDegrees(atan2(fx, -fz))

                    val compass = compassTracker.camera.value
                    val loc = locationTracker.state.value

                    nav = engine.update(
                        FrameInput(
                            camX = pose.tx().toDouble(),
                            camY = pose.ty().toDouble(),
                            camZ = pose.tz().toDouble(),
                            camAlphaDeg = camAlpha,
                            camHorizontality = hypot(fx, fz),
                            compassBearingDeg =
                                if (compass.hasReading) compass.bearing.toDouble() else null,
                            compassHorizontality = compass.horizontality.toDouble(),
                            compassAccuracy = compass.accuracy,
                            lat = loc.latitude,
                            lon = loc.longitude,
                            gpsAccuracyM = loc.accuracy,
                            floorPlaneY = loop.floorPlaneY
                        )
                    )
                }
            }
        ) {
            // A small fixed pool of arrows is re-used as the user walks, so
            // models are loaded once instead of once per route point.
            for (slot in 0 until ARNavigationEngine.POOL) {
                key(slot) {
                    val model = rememberModelInstance(modelLoader, "direction_arrow.glb")
                    val placement = nav.arrows.firstOrNull { it.slot == slot }

                    if (model != null && placement != null) {
                        ModelNode(
                            modelInstance = model,
                            scaleToUnits = 0.6f,
                            position = Position(placement.x, placement.y, placement.z),
                            rotation = Rotation(x = 0f, y = placement.yawDeg, z = 0f)
                        )
                    }
                }
            }
        }

        // ---- HUD ----
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = Color(0x99000000)
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("←", color = Color.White, fontSize = 20.sp)
                        }
                    }
                    Surface(
                        onClick = { showDebug = !showDebug },
                        shape = RoundedCornerShape(50),
                        color = Color(0x99000000)
                    ) {
                        Text(
                            if (showDebug) "Hide debug" else "Debug",
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                        )
                    }
                }
                InstructionCard(nav)
            }

            if (showDebug) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xB3000000)
                ) {
                    Text(
                        text = nav.debug.ifBlank { "No debug data yet" },
                        modifier = Modifier.padding(12.dp),
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun InstructionCard(nav: ARNavState) {
    val container = when (nav.phase) {
        NavPhase.NAVIGATING -> Color(0xE62457D6)
        NavPhase.ARRIVED -> Color(0xE61B8A3B)
        NavPhase.OFF_ROUTE, NavPhase.TRACKING_LOST -> Color(0xE6C0392B)
        else -> Color(0xE6333333)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = container
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (nav.symbol.isNotEmpty()) {
                Text(
                    text = nav.symbol,
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold
                )
                Box(modifier = Modifier.width(16.dp))
            }
            Column {
                Text(
                    text = nav.title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (nav.detail.isNotBlank()) {
                    Text(
                        text = nav.detail,
                        color = Color.White.copy(alpha = 0.9f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Camera and location access needed",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "AR navigation uses the camera to draw arrows on the ground " +
                    "and your location to know where you are on campus.",
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Button(onClick = onGrant) { Text("Allow access") }
        TextButton(onClick = onBack) { Text("Back") }
    }
}

/**
 * Height of the lowest upward-facing plane that is a plausible distance below
 * the phone. Tables and benches sit higher, so the lowest one is the floor.
 */
private fun findFloorY(session: Session, cameraY: Double): Double? {
    var best: Double? = null
    for (plane in session.getAllTrackables(Plane::class.java)) {
        if (plane.trackingState != TrackingState.TRACKING) continue
        if (plane.subsumedBy != null) continue
        if (plane.type != Plane.Type.HORIZONTAL_UPWARD_FACING) continue

        val y = plane.centerPose.ty().toDouble()
        val drop = cameraY - y
        if (drop < 0.7 || drop > 2.2) continue

        if (best == null || y < best) best = y
    }
    return best
}
