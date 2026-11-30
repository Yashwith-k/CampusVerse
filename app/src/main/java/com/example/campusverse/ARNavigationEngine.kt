package com.example.campusverse

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class NavPhase {
    NO_ROUTE,
    WAITING_GPS,
    CALIBRATING,
    TRACKING_LOST,
    NAVIGATING,
    OFF_ROUTE,
    ARRIVED
}

/** One arrow to draw, in ARCore world coordinates. */
data class ArrowPlacement(
    val slot: Int,
    val x: Float,
    val y: Float,
    val z: Float,
    /** Rotation about the world Y axis, in degrees, for the arrow model. */
    val yawDeg: Float
)

data class ARNavState(
    val phase: NavPhase = NavPhase.WAITING_GPS,
    val title: String = "Finding your location…",
    val detail: String = "",
    val symbol: String = "",
    val arrows: List<ArrowPlacement> = emptyList(),
    val floorFound: Boolean = false,
    val remainingMeters: Double? = null,
    val debug: String = ""
)

/** Everything the engine needs from one AR frame plus the latest sensor readings. */
data class FrameInput(
    val camX: Double,
    val camY: Double,
    val camZ: Double,
    /** AR yaw of the camera's viewing direction (see [GeoAligner]). */
    val camAlphaDeg: Double,
    /** 1 = camera looks at the horizon, 0 = straight up or down. */
    val camHorizontality: Double,
    val compassBearingDeg: Double?,
    val compassHorizontality: Double,
    /** SensorManager.SENSOR_STATUS_* */
    val compassAccuracy: Int,
    val lat: Double?,
    val lon: Double?,
    val gpsAccuracyM: Float?,
    /** Height of the floor plane ARCore currently sees, if any. */
    val floorPlaneY: Double?
)

/**
 * Decides what the AR view should show. Pure Kotlin so it can be tested
 * without a device.
 */
class ARNavigationEngine(private val routePoints: List<GPSPoint>) {

    companion object {
        /** Arrow models in the pool. */
        const val POOL = 10
        /** Metres between arrows along the route. */
        const val SPACING = 2.5
        const val MAX_FIRST_FIX_ACCURACY_M = 20f
        const val OFF_ROUTE_M = 25.0
        const val ARRIVED_M = 6.0
        private const val WALKING_M_PER_MIN = 78.0
        private const val DEFAULT_PHONE_HEIGHT_M = 1.4
        private const val MIN_HORIZONTALITY = 0.6
        private const val STEADY_DEG = 3.0
        private const val GOOD_COMPASS_ACCURACY = 2
    }

    val aligner = GeoAligner()

    private var path: RoutePath? = null
    private var lastAlpha: Double? = null
    private var lastFixLat: Double? = null
    private var lastFixLon: Double? = null
    private var floorY: Double? = null
    private var arrived = false

    fun reset() {
        aligner.reset()
        path = null
        lastAlpha = null
        lastFixLat = null
        lastFixLon = null
        arrived = false
    }

    fun update(f: FrameInput): ARNavState {
        if (routePoints.size < 2) {
            return ARNavState(
                phase = NavPhase.NO_ROUTE,
                title = "No route selected",
                detail = "Go back and choose a start point and destination."
            )
        }

        updateFloor(f)
        sampleCompass(f)

        if (!aligner.hasReference) {
            val acc = f.gpsAccuracyM
            if (f.lat != null && f.lon != null && acc != null && acc <= MAX_FIRST_FIX_ACCURACY_M) {
                aligner.setReference(f.lat, f.lon, f.camX, f.camZ)
                path = RoutePath.fromGps(routePoints, aligner)
                lastFixLat = f.lat
                lastFixLon = f.lon
            } else {
                return ARNavState(
                    phase = NavPhase.WAITING_GPS,
                    title = "Finding your location…",
                    detail = if (acc != null) {
                        "GPS accuracy is ${acc.roundToInt()} m. Stand somewhere with open sky."
                    } else {
                        "Waiting for a GPS fix."
                    },
                    floorFound = floorY != null
                )
            }
        }

        val routePath = path
        if (routePath == null || !routePath.isUsable) {
            return ARNavState(
                phase = NavPhase.NO_ROUTE,
                title = "Route is too short",
                detail = "This route has too few points to navigate."
            )
        }

        if (!aligner.yawConfident) {
            val pct = (aligner.yawProgress * 100).roundToInt()
            val poorCompass = f.compassAccuracy < GOOD_COMPASS_ACCURACY
            return ARNavState(
                phase = NavPhase.CALIBRATING,
                title = "Calibrating compass… $pct%",
                detail = if (poorCompass) {
                    "Compass is inaccurate. Move your phone in a figure-8, then hold it upright."
                } else {
                    "Hold your phone upright and look ahead steadily."
                },
                floorFound = floorY != null
            )
        }

        applyGpsCorrection(f)

        val user = aligner.arToEnu(f.camX, f.camZ)
        val proj = routePath.project(user.e, user.n)
        val remaining = routePath.total - proj.distanceAlong
        val debug = debugText(f, proj, remaining)

        if (arrived || (remaining <= ARRIVED_M && proj.crossTrack <= OFF_ROUTE_M)) {
            arrived = true
            return ARNavState(
                phase = NavPhase.ARRIVED,
                title = "You have arrived",
                detail = "Your destination is here.",
                symbol = "✓",
                floorFound = floorY != null,
                remainingMeters = 0.0,
                debug = debug
            )
        }

        if (proj.crossTrack > OFF_ROUTE_M) {
            return ARNavState(
                phase = NavPhase.OFF_ROUTE,
                title = "You're off the route",
                detail = "About ${proj.crossTrack.roundToInt()} m from the nearest path. " +
                        "Walk back toward the route to continue.",
                symbol = "!",
                floorFound = floorY != null,
                remainingMeters = remaining,
                debug = debug
            )
        }

        val turn = routePath.nextTurn(proj.distanceAlong)
        val remainingText = "${remaining.roundToInt()} m left · " +
                "about ${ceil(remaining / WALKING_M_PER_MIN).toInt().coerceAtLeast(1)} min"

        val title: String
        val symbol: String
        if (turn != null && turn.distanceAhead < 40.0) {
            val dist = turn.distanceAhead.roundToInt().coerceAtLeast(1)
            val right = turn.angle > 0
            val size = abs(turn.angle)
            val verb = when {
                size < 60 -> if (right) "Bear right" else "Bear left"
                size < 120 -> if (right) "Turn right" else "Turn left"
                else -> if (right) "Sharp right" else "Sharp left"
            }
            title = "$verb in $dist m"
            symbol = when {
                size < 60 -> if (right) "↗" else "↖"
                else -> if (right) "↱" else "↰"
            }
        } else {
            title = "Continue straight"
            symbol = "↑"
        }

        return ARNavState(
            phase = NavPhase.NAVIGATING,
            title = title,
            detail = remainingText,
            symbol = symbol,
            arrows = buildArrows(routePath, proj.distanceAlong, f),
            floorFound = floorY != null,
            remainingMeters = remaining,
            debug = debug
        )
    }

    // ---------------------------------------------------------------- internals

    private fun updateFloor(f: FrameInput) {
        val candidate = f.floorPlaneY ?: return
        floorY = floorY?.let { it * 0.8 + candidate * 0.2 } ?: candidate
    }

    /** Collects "AR yaw minus compass bearing" samples while the phone is steady. */
    private fun sampleCompass(f: FrameInput) {
        val bearing = f.compassBearingDeg
        val prev = lastAlpha
        lastAlpha = f.camAlphaDeg

        if (bearing == null) return
        if (f.camHorizontality < MIN_HORIZONTALITY) return
        if (f.compassHorizontality < MIN_HORIZONTALITY) return
        if (f.compassAccuracy < GOOD_COMPASS_ACCURACY) return
        if (prev == null || abs(Geo.normalize180(f.camAlphaDeg - prev)) > STEADY_DEG) return

        aligner.addYawSample(f.camAlphaDeg, bearing)
    }

    private fun applyGpsCorrection(f: FrameInput) {
        val lat = f.lat ?: return
        val lon = f.lon ?: return
        val acc = f.gpsAccuracyM ?: return
        if (lat == lastFixLat && lon == lastFixLon) return // not a new fix
        lastFixLat = lat
        lastFixLon = lon
        aligner.correctWithGps(lat, lon, acc, f.camX, f.camZ)
    }

    private fun buildArrows(routePath: RoutePath, along: Double, f: FrameInput): List<ArrowPlacement> {
        val y = ((floorY ?: (f.camY - DEFAULT_PHONE_HEIGHT_M)) + 0.03).toFloat()
        val firstId = ceil((along + 1.0) / SPACING).toInt()
        val result = ArrayList<ArrowPlacement>()

        for (i in 0 until POOL) {
            val id = firstId + i
            val s = id * SPACING
            if (s > routePath.total) break

            val p = routePath.pointAt(s)
            val (arX, arZ) = aligner.enuToAr(p.e, p.n)
            val alpha = aligner.bearingToAlpha(routePath.bearingAt(s))

            result.add(
                ArrowPlacement(
                    slot = id % POOL,
                    x = arX.toFloat(),
                    y = y,
                    z = arZ.toFloat(),
                    yawDeg = arrowYawForAlpha(alpha)
                )
            )
        }
        return result
    }

    private fun debugText(f: FrameInput, proj: RouteProjection, remaining: Double): String =
        buildString {
            append("GPS acc: ${f.gpsAccuracyM?.let { "%.1f m".format(it) } ?: "--"}\n")
            append("Compass acc: ${f.compassAccuracy}\n")
            append("North offset: ${"%.1f".format(aligner.northOffset)}°\n")
            append("Yaw samples: ${aligner.yawSamples}\n")
            append("Along: ${"%.1f".format(proj.distanceAlong)} m\n")
            append("Cross-track: ${"%.1f".format(proj.crossTrack)} m\n")
            append("Remaining: ${"%.1f".format(remaining)} m\n")
            append("Floor Y: ${floorY?.let { "%.2f".format(it) } ?: "fallback"}")
        }
}

/**
 * Rotation about the world Y axis that makes the arrow model point along the
 * given AR alpha (clockwise-from-above angle from -Z).
 *
 * direction_arrow.glb lies flat with its tip toward +X. Rotating +X by theta
 * about +Y (counter-clockwise from above) gives the direction
 * (cos theta, 0, -sin theta); matching that to (sin alpha, 0, -cos alpha)
 * gives theta = 90 - alpha.
 */
fun arrowYawForAlpha(alphaDeg: Double): Float =
    Geo.normalize360(90.0 - alphaDeg).toFloat()
