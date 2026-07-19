package com.rideconnect.app.service

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.rideconnect.app.R
import com.rideconnect.app.utils.NotificationHelper

class MyFirebaseMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        remoteMessage.notification?.let {
            val title = it.title ?: getString(R.string.rideconnect_default_notification_title)
            val body = it.body ?: ""
            NotificationHelper.showNotification(applicationContext, title, body)
        }
    }

    override fun onNewToken(token: String) {
        // Send token to server to associate with user
    }
}
