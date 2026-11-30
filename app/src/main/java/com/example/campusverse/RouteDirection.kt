
package com.example.campusverse

import kotlin.math.*
import com.google.ar.core.Pose
import io.github.sceneview.math.Position

object RouteDirection {

    private const val EARTH_RADIUS = 6371000.0

    // Calculate bearing from current location to next route point
    fun calculateBearing(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double
    ): Float {

        val lat1 = Math.toRadians(startLat)
        val lat2 = Math.toRadians(endLat)
        val deltaLon = Math.toRadians(endLon - startLon)

        val y = sin(deltaLon) * cos(lat2)

        val x = cos(lat1) * sin(lat2) -
                sin(lat1) * cos(lat2) * cos(deltaLon)

        val bearing = Math.toDegrees(atan2(y, x))

        return ((bearing + 360.0) % 360.0).toFloat()
    }

    // Calculate distance between two GPS points
    fun calculateDistance(
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double
    ): Double {

        val lat1 = Math.toRadians(startLat)
        val lat2 = Math.toRadians(endLat)

        val deltaLat = lat2 - lat1
        val deltaLon = Math.toRadians(endLon - startLon)

        val a = sin(deltaLat / 2).pow(2) +
                cos(lat1) * cos(lat2) *
                sin(deltaLon / 2).pow(2)

        val c = 2 * atan2(sqrt(a), sqrt(1 - a))

        return EARTH_RADIUS * c
    }

    fun gpsPointToAnchorPosition(
        originLat: Double,
        originLon: Double,
        target: GPSPoint,
        cameraPose: Pose,
        anchorPose: Pose,
        originHeading: Float
    ): Position {

        val distance = calculateDistance(
            originLat,
            originLon,
            target.latitude,
            target.longitude
        )

        val bearing = calculateBearing(
            originLat,
            originLon,
            target.latitude,
            target.longitude
        )

        // GPS bearing relative to the phone's heading
        val relativeBearing = Math.toRadians(
            (bearing - originHeading).toDouble()
        )

        // Position in the camera's local coordinate system
        val localX =
            (distance * kotlin.math.sin(relativeBearing)).toFloat()

        val localZ =
            (-distance * kotlin.math.cos(relativeBearing)).toFloat()

        // Transform camera-local position into AR world coordinates
        val worldPosition = cameraPose.transformPoint(
            floatArrayOf(localX, 0f, localZ)
        )

        // Convert world position into anchor-local coordinates
        val anchorPosition = anchorPose
            .inverse()
            .transformPoint(worldPosition)

        return Position(
            anchorPosition[0],
            anchorPosition[1] + 0.05f,
            anchorPosition[2]
        )
    }
    // Difference between route bearing and phone heading
    fun calculateRelativeAngle(
        routeBearing: Float,
        phoneHeading: Float
    ): Float {

        return ((routeBearing - phoneHeading + 540f) % 360f) - 180f
    }


    fun findNextWaypointIndex(
        currentLat: Double,
        currentLon: Double,
        points: List<GPSPoint>
    ): Int {

        if (points.size < 2) return -1

        val latScale = 111320.0
        val lonScale = 111320.0 * kotlin.math.cos(
            Math.toRadians(currentLat)
        )

        var nearestSegment = -1
        var minimumDistance = Double.MAX_VALUE

        for (i in 0 until points.lastIndex) {

            val start = points[i]
            val end = points[i + 1]

            val ax = (start.longitude - currentLon) * lonScale
            val ay = (start.latitude - currentLat) * latScale

            val bx = (end.longitude - currentLon) * lonScale
            val by = (end.latitude - currentLat) * latScale

            val dx = bx - ax
            val dy = by - ay

            val lengthSquared = dx * dx + dy * dy

            val t = if (lengthSquared == 0.0) {
                0.0
            } else {
                (-(ax * dx + ay * dy) / lengthSquared)
                    .coerceIn(0.0, 1.0)
            }

            val closestX = ax + t * dx
            val closestY = ay + t * dy

            val distance = kotlin.math.sqrt(
                closestX * closestX + closestY * closestY
            )

            if (distance < minimumDistance) {
                minimumDistance = distance
                nearestSegment = i
            }
        }

        return nearestSegment
    }

}
