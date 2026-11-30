
package com.example.campusverse

class NavigationManager(
    private val storage: RouteStorage
) {
    fun getStartPoints(): List<String> {
        return storage.getRoutes()
            .map { it.startPoint }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun getDestinations(): List<String> {
        return storage.getRoutes()
            .map { it.destination }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun calculateShortestRoute(
        startPoint: String,
        destination: String
    ): RoutePathResult? {
        val savedRoutes = storage.getRoutes()

        if (savedRoutes.isEmpty()) return null

        val graph = RouteGraph(savedRoutes)

        return graph.findShortestPath(
            startPointName = startPoint,
            destinationName = destination
        )
    }

    /**
     * The saved junction (route start or end) closest to a GPS position,
     * with the distance to it in metres. Used to start navigation from the
     * student's current location.
     */
    fun nearestJunction(latitude: Double, longitude: Double): Pair<String, Double>? {
        var bestName: String? = null
        var bestDistance = Double.MAX_VALUE

        storage.getRoutes().forEach { route ->
            val ends = listOfNotNull(
                route.points.firstOrNull()?.let { route.startPoint to it },
                route.points.lastOrNull()?.let { route.destination to it }
            )
            ends.forEach { (name, point) ->
                if (name.isBlank()) return@forEach
                val d = RouteDirection.calculateDistance(
                    latitude, longitude, point.latitude, point.longitude
                )
                if (d < bestDistance) {
                    bestDistance = d
                    bestName = name
                }
            }
        }

        return bestName?.let { it to bestDistance }
    }
}
