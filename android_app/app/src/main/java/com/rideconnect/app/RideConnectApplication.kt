package com.rideconnect.app

import android.app.Application
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.mapbox.common.MapboxOptions

class RideConnectApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            // Initialize Mapbox access token
            MapboxOptions.accessToken = "pk.eyJ1IjoiYmxhemVmdXJ5IiwiYSI6ImNtb2lkaDNqNDAxbGgycnMydnJkdDRnbGkifQ.n7tyTtV9h5miy7oXcGALxA"

            // Enable offline persistence for Firebase Realtime Database
            FirebaseDatabase.getInstance("https://rideconnect-90e39-default-rtdb.firebaseio.com/").setPersistenceEnabled(true)
            
            // Enable Firebase Crashlytics
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
