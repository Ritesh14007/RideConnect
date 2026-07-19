package com.rideconnect.app.models

import com.google.android.gms.location.Priority

enum class TrackingMode(
    val label: String,
    val priority: Int,
    val intervalMs: Long,
    val minIntervalMs: Long,
    val uploadIntervalMs: Long,
    val uploadDistanceMeters: Float,
    val icon: String
) {
    HIGH_ACCURACY("High Accuracy", Priority.PRIORITY_HIGH_ACCURACY, 3000L, 2000L, 5000L, 5f, "⚡"),
    BALANCED("Balanced", Priority.PRIORITY_BALANCED_POWER_ACCURACY, 8000L, 5000L, 10000L, 15f, "⚖️"),
    BATTERY_SAVER("Battery Saver", Priority.PRIORITY_LOW_POWER, 15000L, 10000L, 20000L, 30f, "🔋")
}
