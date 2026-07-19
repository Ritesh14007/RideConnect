package com.rideconnect.app

import android.app.Application
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.crashlytics.FirebaseCrashlytics

class RideConnectApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            // Enable offline persistence for Firebase Realtime Database
            FirebaseDatabase.getInstance("https://rideconnect-90e39-default-rtdb.firebaseio.com/").setPersistenceEnabled(true)
            
            // Enable Firebase Crashlytics
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(true)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
