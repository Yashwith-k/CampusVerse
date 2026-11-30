
package com.example.campusverse

import kotlin.math.*

data class RoutePathResult(
    val points: List<GPSPoint>,
    val totalDistance: Double,
    val routeNames: List<String>
)

class RouteGraph(
    private val savedRoutes: List<SavedRoute>
) {
    private data class Edge(
        val destination: String,
        val distance: Double,
        val points: List<GPSPoint>,
        val routeName: String
    )

    companion object {
        private const val CONNECTION_RADIUS_METERS = 15.0

        /** Endpoints this close are the same physical junction even if named differently. */
        private const val SAME_PLACE_METERS = 8.0
    }

    /** Junction names match regardless of case and stray spaces. */
    private fun sameName(a: String, b: String): Boolean =
        a.trim().equals(b.trim(), ignoreCase = true)

    private fun distance(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val earthRadius = 6371000.0

        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)

        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) *
                cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)

        return earthRadius * 2 *
                atan2(sqrt(a), sqrt(1 - a))
    }

    fun findShortestPath(
        startPointName: String,
        destinationName: String
    ): RoutePathResult? {

        val graph = mutableMapOf<String, MutableList<Edge>>()
        val nodes = mutableMapOf<String, GPSPoint>()
        val nodeNames = mutableMapOf<String, String>()
        val sourceNodes = mutableSetOf<String>()
        val destinationNodes = mutableSetOf<String>()

        savedRoutes.forEachIndexed { index, route ->

            if (route.points.size < 2) return@forEachIndexed

            val startId = "start_$index"
            val endId = "end_$index"

            val firstPoint = route.points.first()
            val lastPoint = route.points.last()

            nodes[startId] = firstPoint
            nodes[endId] = lastPoint

            nodeNames[startId] = route.startPoint.trim()
            nodeNames[endId] = route.destination.trim()

            // Forward direction
            graph.getOrPut(startId) { mutableListOf() }.add(
                Edge(
                    destination = endId,
                    distance = route.distance.toDouble(),
                    points = route.points,
                    routeName = route.name
                )
            )

            // Reverse direction
            graph.getOrPut(endId) { mutableListOf() }.add(
                Edge(
                    destination = startId,
                    distance = route.distance.toDouble(),
                    points = route.points.reversed(),
                    routeName = route.name
                )
            )

            // Source can be either end of the recorded route
            if (sameName(route.startPoint, startPointName)) {
                sourceNodes.add(startId)
            }

            if (sameName(route.destination, startPointName)) {
                sourceNodes.add(endId)
            }

// Destination can also be either end of the recorded route
            if (sameName(route.destination, destinationName)) {
                destinationNodes.add(endId)
            }

            if (sameName(route.startPoint, destinationName)) {
                destinationNodes.add(startId)
            }
        }

        if (sourceNodes.isEmpty() || destinationNodes.isEmpty()) {
            return null
        }

        // Connect route endpoints within 15 metres.
        val entries = nodes.entries.toList()

        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {

                val first = entries[i]
                val second = entries[j]

                val gap = distance(
                    first.value.latitude,
                    first.value.longitude,
                    second.value.latitude,
                    second.value.longitude
                )

                val sameJunction = nodeNames[first.key]
                    ?.equals(nodeNames[second.key], ignoreCase = true) == true

                if ((sameJunction && gap <= CONNECTION_RADIUS_METERS) ||
                    gap <= SAME_PLACE_METERS
                ) {

                    graph.getOrPut(first.key) { mutableListOf() }.add(
                        Edge(
                            destination = second.key,
                            distance = gap,
                            points = listOf(first.value, second.value),
                            routeName = ""
                        )
                    )

                    graph.getOrPut(second.key) { mutableListOf() }.add(
                        Edge(
                            destination = first.key,
                            distance = gap,
                            points = listOf(second.value, first.value),
                            routeName = ""
                        )
                    )
                }
            }
        }

        // Dijkstra's algorithm with multiple possible starting routes.
        val distances = mutableMapOf<String, Double>()
        val previous = mutableMapOf<String, Pair<String, Edge>>()
        val queue = mutableSetOf<String>()

        nodes.keys.forEach { node ->
            distances[node] = Double.POSITIVE_INFINITY
            queue.add(node)
        }

        sourceNodes.forEach { source ->
            distances[source] = 0.0
        }

        var foundDestination: String? = null

        while (queue.isNotEmpty()) {

            val current = queue.minByOrNull {
                distances[it] ?: Double.POSITIVE_INFINITY
            } ?: break

            if (distances[current] == Double.POSITIVE_INFINITY) break

            queue.remove(current)

            if (current in destinationNodes) {
                foundDestination = current
                break
            }

            graph[current]?.forEach { edge ->

                if (edge.destination !in queue) return@forEach

                val newDistance =
                    distances[current]!! + edge.distance

                if (newDistance < distances[edge.destination]!!) {

                    distances[edge.destination] = newDistance

                    previous[edge.destination] =
                        current to edge
                }
            }
        }

        val destination = foundDestination ?: return null

        // Reconstruct the selected path.
        val pathEdges = mutableListOf<Edge>()
        var current = destination

        while (current !in sourceNodes) {

            val step = previous[current] ?: return null

            pathEdges.add(step.second)
            current = step.first
        }

        pathEdges.reverse()


        val finalPoints = mutableListOf<GPSPoint>()
        val routeNames = mutableListOf<String>()

        pathEdges.forEach { edge ->

            // Ignore artificial connector points.
            if (edge.routeName.isBlank()) {
                return@forEach
            }

            val segmentPoints = edge.points.toMutableList()

            if (segmentPoints.isEmpty()) return@forEach

            // Snap the next route's first point to the
            // previous route's ending point.
            if (finalPoints.isNotEmpty()) {

                val previousPoint = finalPoints.last()
                val nextPoint = segmentPoints.first()

                val gap = distance(
                    previousPoint.latitude,
                    previousPoint.longitude,
                    nextPoint.latitude,
                    nextPoint.longitude
                )

                if (gap <= CONNECTION_RADIUS_METERS) {

                    segmentPoints[0] = previousPoint
                }
            }

            finalPoints.addAll(segmentPoints)

            routeNames.add(edge.routeName)
        }


        return RoutePathResult(
            points = finalPoints.distinctBy {
                "${it.latitude},${it.longitude}"
            },
            totalDistance = distances[destination] ?: 0.0,
            routeNames = routeNames.distinct()
        )
    }
}
