package com.rideconnect.app.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.rideconnect.app.MainActivity
import com.rideconnect.app.R
import com.rideconnect.app.repository.FirebaseRepository
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

class RideTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var locationTracker: LocationTracker
    private val repository = FirebaseRepository()

    private var ridersObserverJob: Job? = null
    private val notifiedSosRiders = mutableSetOf<String>()

    private var rideId: String = ""
    private var riderId: String = ""
    private var displayName: String = ""
    private var phoneNumber: String = ""
    private var destLat: Double = 0.0
    private var destLng: Double = 0.0

    private var lastLocation: Location? = null
    private var lastFirebaseUploadTime: Long = 0
    private var topSpeedKmh: Float = 0f
    private var locationJob: Job? = null
    private var activeTrackingMode = com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY

    private var profileListenerJob: Job? = null
    private var sharingLocation = true
    private var visibilityStatus = "EVERYONE"

    override fun onCreate() {
        super.onCreate()
        locationTracker = LocationTracker(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        rideId = intent.getStringExtra("RIDE_ID").orEmpty()
        riderId = intent.getStringExtra("RIDER_ID").orEmpty()
        displayName = intent.getStringExtra("DISPLAY_NAME").orEmpty()
        phoneNumber = intent.getStringExtra("PHONE_NUMBER").orEmpty()
        destLat = intent.getDoubleExtra("DEST_LAT", 0.0)
        destLng = intent.getDoubleExtra("DEST_LNG", 0.0)

        val modeStr = intent.getStringExtra("TRACKING_MODE")
        val newMode = modeStr?.let {
            try {
                com.rideconnect.app.models.TrackingMode.valueOf(it)
            } catch (e: Exception) {
                com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY
            }
        } ?: com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY

        if (rideId.isBlank() || riderId.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (isServiceRunning.value && activeRideId.value == rideId) {
            // Already running for this ride. Just update the tracking mode if it changed.
            if (activeTrackingMode != newMode) {
                activeTrackingMode = newMode
                startLocationTracking()
            }
            return START_STICKY
        }

        activeTrackingMode = newMode

        // Start as foreground service
        createNotificationChannel()
        val notification = createNotification()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        isServiceRunning.value = true
        activeRideId.value = rideId

        startLocationTracking()
        startRidersObserver()
        observeUserProfileSettings()

        return START_STICKY
    }

    private fun startLocationTracking() {
        locationJob?.cancel()
        locationJob = serviceScope.launch {
            try {
                locationTracker.getLocationUpdates(activeTrackingMode).collect { location ->
                    currentLocation.value = location
                    
                    val speedMps = if (location.hasSpeed()) location.speed else 0f
                    val speedKmh = speedMps * 3.6f
                    currentSpeedKmh.value = speedKmh
                    
                    if (speedKmh > topSpeedKmh) {
                        topSpeedKmh = speedKmh
                    }

                    // Calculate distance remaining
                    var distKm: Float? = null
                    if (destLat != 0.0 && destLng != 0.0) {
                        val results = FloatArray(1)
                        Location.distanceBetween(
                            location.latitude, location.longitude,
                            destLat, destLng, results
                        )
                        distKm = results[0] / 1000f
                        distanceToDestinationKm.value = distKm
                    } else {
                        distanceToDestinationKm.value = null
                    }

                    // Calculate ETA
                    if (distKm != null && distKm > 0) {
                        if (speedKmh > 5f) {
                            val hours = distKm / speedKmh
                            timeToDestMinutes.value = (hours * 60).toInt()
                        } else {
                            timeToDestMinutes.value = null
                        }
                    } else {
                        timeToDestMinutes.value = null
                    }

                    // Calculate bearing
                    val currentBearing = when {
                        location.hasBearing() -> location.bearing
                        lastLocation != null -> lastLocation!!.bearingTo(location)
                        else -> 0f
                    }
                    bearing.value = currentBearing

                    // Adaptive Throttling: Upload to Firebase if we've moved > threshold or time interval has passed
                    val timeSinceLastUpload = System.currentTimeMillis() - lastFirebaseUploadTime
                    val distanceMoved = lastLocation?.distanceTo(location) ?: (activeTrackingMode.uploadDistanceMeters + 1f)

                    val isVisible = sharingLocation && visibilityStatus != "NONE"
                    if (isVisible && (timeSinceLastUpload > activeTrackingMode.uploadIntervalMs || distanceMoved > activeTrackingMode.uploadDistanceMeters)) {
                        launch(Dispatchers.IO) {
                            try {
                                repository.updateRiderLocation(
                                    rideId = rideId,
                                    riderId = riderId,
                                    lat = location.latitude,
                                    lng = location.longitude,
                                    displayName = displayName,
                                    phoneNumber = phoneNumber,
                                    speedKmh = speedKmh.toDouble(),
                                    bearing = currentBearing.toDouble()
                                )
                            } catch (e: Exception) {
                                FirebaseCrashlytics.getInstance().recordException(e)
                            }
                        }
                        lastFirebaseUploadTime = System.currentTimeMillis()
                        lastLocation = location
                    }
                }
            } catch (e: Exception) {
                FirebaseCrashlytics.getInstance().recordException(e)
            }
        }
    }

    private fun startRidersObserver() {
        notifiedSosRiders.clear()
        ridersObserverJob?.cancel()
        ridersObserverJob = serviceScope.launch {
            try {
                repository.observeRiders(rideId).collect { ridersList ->
                    ridersList.forEach { rider ->
                        if (rider.isSos && rider.id != riderId && rider.id !in notifiedSosRiders) {
                            notifiedSosRiders.add(rider.id)
                            com.rideconnect.app.utils.NotificationHelper.showNotification(
                                applicationContext,
                                "Emergency Alert",
                                "${rider.name} has triggered an SOS emergency!"
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                FirebaseCrashlytics.getInstance().recordException(e)
            }
        }
    }

    private fun observeUserProfileSettings() {
        profileListenerJob?.cancel()
        profileListenerJob = serviceScope.launch {
            try {
                repository.observeUserProfile(riderId, null).collect { profile ->
                    profile?.let {
                        sharingLocation = it.sharingLocation
                        visibilityStatus = it.visibilityStatus
                    }
                }
            } catch (e: Exception) {
                FirebaseCrashlytics.getInstance().recordException(e)
            }
        }
    }

    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("RideConnect Active Ride")
            .setContentText("Tracking your live location in the background...")
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Ride Tracking Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(serviceChannel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning.value = false
        activeRideId.value = null
        currentLocation.value = null
        currentSpeedKmh.value = 0f
        distanceToDestinationKm.value = null
        timeToDestMinutes.value = null
        bearing.value = 0f
        ridersObserverJob?.cancel()
        profileListenerJob?.cancel()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "ride_tracking_channel"
        private const val NOTIFICATION_ID = 12345

        val isServiceRunning = MutableStateFlow(false)
        val activeRideId = MutableStateFlow<String?>(null)
        val currentLocation = MutableStateFlow<Location?>(null)
        val currentSpeedKmh = MutableStateFlow<Float>(0f)
        val distanceToDestinationKm = MutableStateFlow<Float?>(null)
        val timeToDestMinutes = MutableStateFlow<Int?>(null)
        val bearing = MutableStateFlow<Float>(0f)
    }
}
