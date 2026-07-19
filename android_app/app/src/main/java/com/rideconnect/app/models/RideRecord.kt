package com.rideconnect.app.models

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ride_records")
data class RideRecord(
    @PrimaryKey val id: String = "",
    val name: String = "",
    val date: Long = System.currentTimeMillis(),
    val distanceKm: Double = 0.0,
    val topSpeedKmh: Double = 0.0,
    val avgSpeedKmh: Double = 0.0,
    val durationMinutes: Int = 0,
    val destination: String = "",
    val waypoints: List<Waypoint> = emptyList()
)
