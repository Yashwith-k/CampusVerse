
package com.example.campusverse

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SavedRoute(
    val id: Long,
    val name: String,
    val startPoint: String,
    val destination: String,
    val distance: Float,
    val createdAt: Long,
    val points: List<GPSPoint>
)

class RouteStorage(context: Context) {

    private val preferences = context.getSharedPreferences(
        "campusverse_routes",
        Context.MODE_PRIVATE
    )

    fun saveRoute(route: SavedRoute) {
        val routes = getRoutes().toMutableList()

        // Prevent accidental duplicate saving.
        if (routes.any { it.id == route.id }) return

        routes.add(route)

        val array = JSONArray()

        routes.forEach { item ->
            val pointsArray = JSONArray()

            item.points.forEach { point ->
                pointsArray.put(
                    JSONObject().apply {
                        put("latitude", point.latitude)
                        put("longitude", point.longitude)
                        put("accuracy", point.accuracy)
                        put("timestamp", point.timestamp)
                    }
                )
            }

            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("startPoint", item.startPoint)
                    put("destination", item.destination)
                    put("distance", item.distance)
                    put("createdAt", item.createdAt)
                    put("points", pointsArray)
                }
            )
        }

        preferences.edit()
            .putString("saved_routes", array.toString())
            .apply()
    }

    fun getRoutes(): List<SavedRoute> {
        val json = preferences.getString("saved_routes", null)
            ?: return emptyList()

        return try {
            val array = JSONArray(json)
            val routes = mutableListOf<SavedRoute>()

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val pointsArray = item.getJSONArray("points")

                val points = mutableListOf<GPSPoint>()

                for (j in 0 until pointsArray.length()) {
                    val point = pointsArray.getJSONObject(j)

                    points.add(
                        GPSPoint(
                            latitude = point.getDouble("latitude"),
                            longitude = point.getDouble("longitude"),
                            accuracy = point.getDouble("accuracy").toFloat(),
                            timestamp = point.getLong("timestamp")
                        )
                    )
                }

                routes.add(
                    SavedRoute(
                        id = item.getLong("id"),
                        name = item.getString("name"),
                        startPoint = item.getString("startPoint"),
                        destination = item.getString("destination"),
                        distance = item.getDouble("distance").toFloat(),
                        createdAt = item.getLong("createdAt"),
                        points = points
                    )
                )
            }

            routes
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun deleteRoute(id: Long) {
        val remaining = getRoutes().filterNot { it.id == id }

        val array = JSONArray()

        remaining.forEach { route ->
            val pointsArray = JSONArray()

            route.points.forEach { point ->
                pointsArray.put(
                    JSONObject().apply {
                        put("latitude", point.latitude)
                        put("longitude", point.longitude)
                        put("accuracy", point.accuracy)
                        put("timestamp", point.timestamp)
                    }
                )
            }

            array.put(
                JSONObject().apply {
                    put("id", route.id)
                    put("name", route.name)
                    put("startPoint", route.startPoint)
                    put("destination", route.destination)
                    put("distance", route.distance)
                    put("createdAt", route.createdAt)
                    put("points", pointsArray)
                }
            )
        }

        preferences.edit()
            .putString("saved_routes", array.toString())
            .apply()
    }
}
