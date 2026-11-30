package com.example.campusverse

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure-Kotlin geometry used by AR navigation. Nothing in here depends on
 * Android or ARCore, so it can be unit tested on the JVM.
 *
 * Conventions
 *  - ENU: east / north offsets in metres from a reference lat/lon.
 *  - Bearing: degrees clockwise from true north.
 *  - AR yaw ("alpha"): degrees clockwise (seen from above) from the AR world
 *    -Z axis. A horizontal AR vector (dx, dz) has alpha = atan2(dx, -dz).
 *    Bearing and alpha differ by a constant, the "north offset" k:
 *    alpha = bearing + k.
 */
data class Enu(val e: Double, val n: Double)

object Geo {
    const val M_PER_DEG_LAT = 111_320.0

    fun normalize360(a: Double): Double = ((a % 360.0) + 360.0) % 360.0

    fun normalize180(a: Double): Double = normalize360(a + 180.0) - 180.0

    fun bearingOf(dE: Double, dN: Double): Double =
        normalize360(Math.toDegrees(atan2(dE, dN)))
}

/** Exponential average of angles that is safe across the 359 -> 0 wrap. */
class CircularAverage(private val minAlpha: Double) {
    private var s = 0.0
    private var c = 0.0

    var count = 0
        private set

    fun add(deg: Double) {
        val r = Math.toRadians(deg)
        // Behaves like a plain mean for the first samples, then settles to minAlpha.
        val a = max(minAlpha, 1.0 / (count + 1))
        s += a * (sin(r) - s)
        c += a * (cos(r) - c)
        count++
    }

    val value: Double
        get() = Geo.normalize360(Math.toDegrees(atan2(s, c)))

    /** 1.0 = every sample agreed, lower = noisy / inconsistent. */
    val concentration: Double
        get() = hypot(s, c)

    fun reset() {
        s = 0.0
        c = 0.0
        count = 0
    }
}

/**
 * Maps between GPS (lat/lon) and the ARCore world frame.
 *
 * ARCore tracks motion very accurately over short distances but has no idea
 * where north is or where on Earth it is. GPS and the compass know both but
 * are noisy. This class lets ARCore carry the short-term position while GPS
 * and compass slowly pull the alignment toward the truth.
 */
class GeoAligner {

    companion object {
        const val MIN_YAW_SAMPLES = 15
        const val MIN_YAW_CONCENTRATION = 0.96
    }

    var hasReference = false
        private set
    var refLat = 0.0
        private set
    var refLon = 0.0
        private set

    // AR world position that corresponds to ENU (offE, offN).
    private var arRefX = 0.0
    private var arRefZ = 0.0
    private var offE = 0.0
    private var offN = 0.0

    private val north = CircularAverage(0.03)

    /** alpha - bearing, in degrees. */
    val northOffset: Double get() = north.value

    val yawSamples: Int get() = north.count

    val yawConfident: Boolean
        get() = north.count >= MIN_YAW_SAMPLES &&
                north.concentration >= MIN_YAW_CONCENTRATION

    val yawProgress: Float
        get() = min(1f, north.count / MIN_YAW_SAMPLES.toFloat())

    fun reset() {
        hasReference = false
        offE = 0.0
        offN = 0.0
        north.reset()
    }

    fun toEnu(lat: Double, lon: Double): Enu = Enu(
        (lon - refLon) * Geo.M_PER_DEG_LAT * cos(Math.toRadians(refLat)),
        (lat - refLat) * Geo.M_PER_DEG_LAT
    )

    fun toGeo(e: Double, n: Double): Pair<Double, Double> = Pair(
        refLat + n / Geo.M_PER_DEG_LAT,
        refLon + e / (Geo.M_PER_DEG_LAT * cos(Math.toRadians(refLat)))
    )

    fun setReference(lat: Double, lon: Double, arX: Double, arZ: Double) {
        refLat = lat
        refLon = lon
        arRefX = arX
        arRefZ = arZ
        offE = 0.0
        offN = 0.0
        hasReference = true
    }

    fun addYawSample(arAlphaDeg: Double, compassBearingDeg: Double) {
        north.add(Geo.normalize360(arAlphaDeg - compassBearingDeg))
    }

    fun arToEnu(arX: Double, arZ: Double): Enu {
        val dx = arX - arRefX
        val dz = arZ - arRefZ
        val dist = hypot(dx, dz)
        if (dist < 1e-9) return Enu(offE, offN)
        val alpha = Math.toDegrees(atan2(dx, -dz))
        val bearing = Math.toRadians(alpha - northOffset)
        return Enu(offE + dist * sin(bearing), offN + dist * cos(bearing))
    }

    /** Returns the AR world (x, z) for an ENU point. */
    fun enuToAr(e: Double, n: Double): Pair<Double, Double> {
        val dE = e - offE
        val dN = n - offN
        val dist = hypot(dE, dN)
        if (dist < 1e-9) return Pair(arRefX, arRefZ)
        val alpha = Math.toRadians(Geo.bearingOf(dE, dN) + northOffset)
        return Pair(arRefX + dist * sin(alpha), arRefZ - dist * cos(alpha))
    }

    /** AR alpha for a direction given as a compass bearing. */
    fun bearingToAlpha(bearingDeg: Double): Double =
        Geo.normalize360(bearingDeg + northOffset)

    /**
     * Gently nudges the alignment toward a GPS fix. Good fixes pull harder than
     * poor ones, and very poor fixes are ignored.
     */
    fun correctWithGps(lat: Double, lon: Double, accuracyM: Float, arX: Double, arZ: Double) {
        if (!hasReference) return
        val weight = when {
            accuracyM <= 5f -> 0.15
            accuracyM <= 10f -> 0.08
            accuracyM <= 20f -> 0.03
            else -> 0.0
        }
        if (weight == 0.0) return

        val gps = toEnu(lat, lon)
        val ar = arToEnu(arX, arZ)
        val errE = gps.e - ar.e
        val errN = gps.n - ar.n

        // A jump this large is far more likely a bad fix than real drift.
        if (hypot(errE, errN) > 40.0) return

        offE += weight * errE
        offN += weight * errN
    }
}

data class RouteProjection(
    val distanceAlong: Double,
    val crossTrack: Double,
    val segment: Int
)

data class UpcomingTurn(
    val distanceAhead: Double,
    /** Positive = clockwise (right), negative = left. */
    val angle: Double
)

/** A walkable polyline in ENU metres with distance-along helpers. */
class RoutePath(rawPoints: List<Enu>) {

    val points: List<Enu>
    private val cum: DoubleArray

    val total: Double get() = cum.last()

    init {
        val deduped = ArrayList<Enu>()
        for (p in rawPoints) {
            val last = deduped.lastOrNull()
            if (last == null || hypot(p.e - last.e, p.n - last.n) >= 0.3) deduped.add(p)
        }
        points = simplify(deduped, 1.5)
        cum = DoubleArray(points.size)
        for (i in 1 until points.size) {
            cum[i] = cum[i - 1] +
                    hypot(points[i].e - points[i - 1].e, points[i].n - points[i - 1].n)
        }
    }

    val isUsable: Boolean get() = points.size >= 2 && total > 1.0

    fun project(e: Double, n: Double): RouteProjection {
        var best = Double.MAX_VALUE
        var bestAlong = 0.0
        var bestSeg = 0
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val dx = b.e - a.e
            val dy = b.n - a.n
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0
            else (((e - a.e) * dx + (n - a.n) * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(e - (a.e + t * dx), n - (a.n + t * dy))
            if (d < best) {
                best = d
                bestAlong = cum[i] + t * (cum[i + 1] - cum[i])
                bestSeg = i
            }
        }
        return RouteProjection(bestAlong, best, bestSeg)
    }

    fun pointAt(s: Double): Enu {
        val d = s.coerceIn(0.0, total)
        var i = 0
        while (i < points.size - 2 && cum[i + 1] < d) i++
        val segLen = cum[i + 1] - cum[i]
        val t = if (segLen == 0.0) 0.0 else (d - cum[i]) / segLen
        return Enu(
            points[i].e + t * (points[i + 1].e - points[i].e),
            points[i].n + t * (points[i + 1].n - points[i].n)
        )
    }

    /** Smoothed travel direction at distance s (looks a little behind and ahead). */
    fun bearingAt(s: Double): Double {
        val a = pointAt(max(0.0, s - 1.0))
        val b = pointAt(min(total, s + 2.0))
        if (hypot(b.e - a.e, b.n - a.n) < 1e-6) {
            val p = points[points.size - 2]
            val q = points.last()
            return Geo.bearingOf(q.e - p.e, q.n - p.n)
        }
        return Geo.bearingOf(b.e - a.e, b.n - a.n)
    }

    /** The first noticeable change of direction ahead of distance s. */
    fun nextTurn(s: Double, minAngle: Double = 35.0, window: Double = 4.0): UpcomingTurn? {
        for (i in 1 until points.lastIndex) {
            val at = cum[i]
            if (at <= s + 1.0) continue
            val before = pointAt(max(0.0, at - window))
            val here = points[i]
            val after = pointAt(min(total, at + window))
            val inB = Geo.bearingOf(here.e - before.e, here.n - before.n)
            val outB = Geo.bearingOf(after.e - here.e, after.n - here.n)
            val angle = Geo.normalize180(outB - inB)
            if (abs(angle) >= minAngle) return UpcomingTurn(at - s, angle)
        }
        return null
    }

    companion object {
        fun fromGps(points: List<GPSPoint>, aligner: GeoAligner): RoutePath =
            RoutePath(points.map { aligner.toEnu(it.latitude, it.longitude) })

        /** Douglas-Peucker: removes GPS jitter while keeping real corners. */
        fun simplify(pts: List<Enu>, tolerance: Double): List<Enu> {
            if (pts.size < 3) return pts
            val keep = BooleanArray(pts.size)
            keep[0] = true
            keep[pts.lastIndex] = true
            val stack = ArrayDeque<IntArray>()
            stack.addLast(intArrayOf(0, pts.lastIndex))
            while (stack.isNotEmpty()) {
                val range = stack.removeLast()
                val first = range[0]
                val last = range[1]
                var maxD = 0.0
                var idx = -1
                for (i in first + 1 until last) {
                    val d = distanceToSegment(pts[i], pts[first], pts[last])
                    if (d > maxD) {
                        maxD = d
                        idx = i
                    }
                }
                if (idx >= 0 && maxD > tolerance) {
                    keep[idx] = true
                    stack.addLast(intArrayOf(first, idx))
                    stack.addLast(intArrayOf(idx, last))
                }
            }
            return pts.filterIndexed { i, _ -> keep[i] }
        }

        private fun distanceToSegment(p: Enu, a: Enu, b: Enu): Double {
            val dx = b.e - a.e
            val dy = b.n - a.n
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0
            else (((p.e - a.e) * dx + (p.n - a.n) * dy) / len2).coerceIn(0.0, 1.0)
            return hypot(p.e - (a.e + t * dx), p.n - (a.n + t * dy))
        }
    }
}
