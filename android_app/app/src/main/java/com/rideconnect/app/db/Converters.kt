package com.rideconnect.app.db

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rideconnect.app.models.Waypoint

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromWaypointList(value: List<Waypoint>?): String {
        val type = object : TypeToken<List<Waypoint>>() {}.type
        return gson.toJson(value, type)
    }

    @TypeConverter
    fun toWaypointList(value: String): List<Waypoint> {
        val type = object : TypeToken<List<Waypoint>>() {}.type
        return gson.fromJson(value, type) ?: emptyList()
    }
}
