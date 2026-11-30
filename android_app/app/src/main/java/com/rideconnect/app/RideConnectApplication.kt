package com.rideconnect.app

import android.app.Application
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.mapbox.common.MapboxOptions

class RideConnectApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            // Initialize Mapbox access token from BuildConfig (configured in secrets.properties)
            if (BuildConfig.MAPBOX_ACCESS_TOKEN.isNotBlank()) {
                MapboxOptions.accessToken = BuildConfig.MAPBOX_ACCESS_TOKEN
            }

            // Enable offline persistence for Firebase Realtime Database (URL from google-services.json)
            FirebaseDatabase.getInstance().setPersistenceEnabled(true)

            // Enable Firebase Crashlytics
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
