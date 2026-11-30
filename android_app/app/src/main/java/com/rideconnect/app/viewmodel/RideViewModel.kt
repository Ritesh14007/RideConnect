package com.rideconnect.app.viewmodel

import android.app.Application
import android.location.Location
import androidx.lifecycle.AndroidViewModel
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.viewModelScope
import com.google.android.gms.maps.model.LatLng
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.rideconnect.app.models.ChatMessage
import com.rideconnect.app.models.Rider
import com.rideconnect.app.models.UserProfile
import com.rideconnect.app.repository.FirebaseRepository
import com.rideconnect.app.repository.JoinRideCheck
import com.rideconnect.app.service.LocationTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class RideViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = FirebaseRepository()
    private val locationTracker = LocationTracker(application)
    private val auth = FirebaseAuth.getInstance()
    private val database = com.rideconnect.app.db.AppDatabase.getDatabase(application)
    private val rideRecordDao = database.rideRecordDao()

    private val _riders = MutableStateFlow<List<Rider>>(emptyList())
    // Throttled version for UI to save battery/CPU
    private val _throttledRiders = MutableStateFlow<List<Rider>>(emptyList())
    val riders = _throttledRiders.asStateFlow()

    private val _currentRideId = MutableStateFlow<String?>(null)
    val currentRideId = _currentRideId.asStateFlow()

    private val _isOnline = MutableStateFlow(true)
    val isOnline = _isOnline.asStateFlow()

    private val _distanceToDestinationKm = MutableStateFlow<Float?>(null)
    val distanceToDestinationKm = _distanceToDestinationKm.asStateFlow()

    private val _isDayMode = MutableStateFlow(false)
    val isDayMode = _isDayMode.asStateFlow()

    private var lastFirebaseUploadTime = 0L
    private var lastLocation: android.location.Location? = null

    // Real-Time Metrics
    private val _currentSpeedKmh = MutableStateFlow(0f)
    val currentSpeedKmh = _currentSpeedKmh.asStateFlow()

    private val _totalDistanceKm = MutableStateFlow(0f)
    val totalDistanceKm = _totalDistanceKm.asStateFlow()

    private val _rideInvites = MutableStateFlow<List<String>>(emptyList())
    val rideInvites = _rideInvites.asStateFlow()

    private val _pendingInvites = MutableStateFlow<List<com.rideconnect.app.models.PendingRideInvite>>(emptyList())
    val pendingInvites = _pendingInvites.asStateFlow()

    private val _rideInviteLabels = MutableStateFlow<Map<String, String>>(emptyMap())
    val rideInviteLabels = _rideInviteLabels.asStateFlow()

    private val _rideActionState = MutableStateFlow<RideActionState>(RideActionState.Idle)
    val rideActionState = _rideActionState.asStateFlow()

    private val _currentWaypoints = MutableStateFlow<List<com.rideconnect.app.models.Waypoint>>(emptyList())
    val currentWaypoints = _currentWaypoints.asStateFlow()

    private val _recentlyReachedWaypoint = MutableStateFlow<com.rideconnect.app.models.Waypoint?>(null)
    val recentlyReachedWaypoint = _recentlyReachedWaypoint.asStateFlow()

    private val _rideOwnerUid = MutableStateFlow<String?>(null)
    val rideOwnerUid = _rideOwnerUid.asStateFlow()

    private val _rideDestination = MutableStateFlow("")
    val rideDestination = _rideDestination.asStateFlow()

    private val _destLat = MutableStateFlow(0.0)
    val destLat = _destLat.asStateFlow()

    private val _destLng = MutableStateFlow(0.0)
    val destLng = _destLng.asStateFlow()

    private val _currentLocation = MutableStateFlow<com.google.android.gms.maps.model.LatLng?>(null)
    val currentLocation = _currentLocation.asStateFlow()


    private var baseLocationJob: Job? = null
    private var locationJob: Job? = null
    private var ridersJob: Job? = null
    private var invitesJob: Job? = null
    private var metaJob: Job? = null
    private var profileJob: Job? = null
    private var localHistoryJob: Job? = null
    private var historyJob: Job? = null
    private val seenInviteIds = mutableSetOf<String>()
    private var isFirstInviteEmission = true
    private val notifiedSosRiders = mutableSetOf<String>()

    private val _rideHistory = MutableStateFlow<List<com.rideconnect.app.models.RideRecord>>(emptyList())
    val rideHistory = _rideHistory.asStateFlow()

    private val _rideDurationMillis = MutableStateFlow(0L)
    val rideDurationMillis = _rideDurationMillis.asStateFlow()

    private val _followMode = MutableStateFlow(FollowMode.FOLLOW_ME)
    val followMode = _followMode.asStateFlow()

    private val _trackingMode = MutableStateFlow(com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY)
    val trackingMode = _trackingMode.asStateFlow()

    private val _timeToDestMinutes = MutableStateFlow<Int?>(null)
    val timeToDestMinutes = _timeToDestMinutes.asStateFlow()

    private var timerJob: Job? = null

    private var topSpeed = 0f
    private var rideStartTime = 0L
    private val currentUserProfile = MutableStateFlow<UserProfile?>(null)

    init {
        loadHistory()
        observeCurrentUserProfile()
        setupNetworkMonitoring()
        startUiThrottling()
        startBaseLocationMonitoring()
        restoreActiveRideIfRunning()
    }

    private fun restoreActiveRideIfRunning() {
        viewModelScope.launch {
            com.rideconnect.app.service.RideTrackingService.activeRideId.collect { rideId ->
                if (rideId != null && _currentRideId.value != rideId) {
                    activateRide(rideId)
                }
            }
        }
    }

    fun toggleDayMode() {
        _isDayMode.value = !_isDayMode.value
    }

    fun setDayMode(isDay: Boolean) {
        _isDayMode.value = isDay
    }

    private fun setupNetworkMonitoring() {
        val connectivityManager = getApplication<Application>().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val networkRequest = android.net.NetworkRequest.Builder()
            .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(networkRequest, object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { _isOnline.value = true }
            override fun onLost(network: android.net.Network) { _isOnline.value = false }
        })
    }

    private fun startBaseLocationMonitoring() {
        baseLocationJob?.cancel()
        baseLocationJob = viewModelScope.launch {
            while (true) {
                try {
                    val context = getApplication<Application>()
                    val fineLoc = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
                    val coarseLoc = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (fineLoc == android.content.pm.PackageManager.PERMISSION_GRANTED || coarseLoc == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        locationTracker.getLocationUpdates().collect { location ->
                            if (_currentRideId.value.isNullOrBlank()) {
                                _currentLocation.value = LatLng(location.latitude, location.longitude)
                            }
                        }
                    }
                } catch (e: SecurityException) {
                    // Ignore security exception, wait for permission
                } catch (e: Exception) {
                    // Ignore other exceptions
                }
                delay(5000)
            }
        }
    }

    private fun startUiThrottling() {
        viewModelScope.launch {
            while (true) {
                _throttledRiders.value = _riders.value
                // In a real app, calculate distance to destination here
                delay(2000)
            }
        }
    }

    private fun loadHistory() {
        auth.currentUser?.uid?.let { uid ->
            // 1. Collect from local Room database flow
            localHistoryJob?.cancel()
            localHistoryJob = viewModelScope.launch {
                rideRecordDao.getAllRideRecords().collect { localRecords ->
                    _rideHistory.value = localRecords
                }
            }

            // 2. Collect from remote Firebase and update local database
            historyJob?.cancel()
            historyJob = viewModelScope.launch {
                try {
                    repository.observeRideHistory(uid).collect { remoteRecords ->
                        rideRecordDao.insertRideRecords(remoteRecords)
                    }
                } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
            }

            // 3. Observe pending invites
            viewModelScope.launch {
                try {
                    repository.observeUserPendingInvites(uid).collect { pendingList ->
                        val newInvites = pendingList.filter { it.rideId !in seenInviteIds }
                        if (!isFirstInviteEmission && newInvites.isNotEmpty()) {
                            val context = getApplication<Application>()
                            newInvites.forEach { invite ->
                                com.rideconnect.app.utils.NotificationHelper.showNotification(
                                    context,
                                    "New Ride Invite",
                                    "You have been invited to join \"${invite.rideName}\""
                                )
                            }
                        }
                        seenInviteIds.clear()
                        seenInviteIds.addAll(pendingList.map { it.rideId })
                        isFirstInviteEmission = false
                        _pendingInvites.value = pendingList
                    }
                } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
            }
        }
    }

    val riderId: String
        get() = auth.currentUser?.uid.orEmpty()

    val riderName: String
        get() {
            val profileName = currentUserProfile.value?.displayName?.trim().orEmpty()
            return if (profileName.isNotBlank() && profileName != "Rider") {
                profileName
            } else {
                auth.currentUser?.email?.substringBefore("@")?.replaceFirstChar { it.uppercase() } ?: "Unknown Rider"
            }
        }

    private val riderPhoneNumber: String
        get() = currentUserProfile.value?.phoneNumber?.trim().orEmpty()

    private fun observeCurrentUserProfile() {
        val currentUser = auth.currentUser ?: return
        profileJob?.cancel()
        profileJob = viewModelScope.launch {
            try {
                repository.observeUserProfile(currentUser.uid, currentUser.email).collect { profile ->
                    currentUserProfile.value = profile
                }
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    fun endRide() {
        val rideId = _currentRideId.value ?: return
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            clearActiveRideState(rideIdToLeave = rideId)
            return
        }

        val durationMin = ((System.currentTimeMillis() - rideStartTime) / 60000).toInt()
        val avgSpeed = if (durationMin > 0) (_totalDistanceKm.value / (durationMin / 60f)) else 0f

        val record = com.rideconnect.app.models.RideRecord(
            name = "Ride at ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}",
            date = System.currentTimeMillis(),
            distanceKm = _totalDistanceKm.value.toDouble(),
            topSpeedKmh = topSpeed.toDouble(),
            avgSpeedKmh = avgSpeed.toDouble(),
            durationMinutes = durationMin,
            destination = _rideDestination.value,
            waypoints = _currentWaypoints.value
        )

        // Reset active ride state immediately so the map & HUD clear without waiting for network
        clearActiveRideState(rideIdToLeave = rideId)

        viewModelScope.launch {
            try {
                // Save to local Room cache first for immediate offline feedback
                rideRecordDao.insertRideRecord(record)
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }

            try {
                repository.saveRideRecord(uid, record)
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    fun startRide(rideName: String, destination: String, destLat: Double, destLng: Double, invitedEmails: List<String>, waypoints: List<com.rideconnect.app.models.Waypoint>, isPublic: Boolean) {
        _rideDestination.value = destination
        _destLat.value = destLat
        _destLng.value = destLng
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            _rideActionState.value = RideActionState.Error("You must be logged in to start a secure ride")
            return
        }
        if (rideName.isBlank()) {
            _rideActionState.value = RideActionState.Error("Ride name is required")
            return
        }

        viewModelScope.launch {
            _rideActionState.value = RideActionState.Loading
            try {
                val inviteResolution = if (invitedEmails.isNotEmpty()) {
                    repository.resolveInviteEmails(invitedEmails)
                } else {
                    com.rideconnect.app.repository.InviteResolutionResult(emptyList(), emptyList())
                }

                if (inviteResolution.missingEmails.isNotEmpty()) {
                    _rideActionState.value = RideActionState.Error(
                        "Unknown rider emails: ${inviteResolution.missingEmails.joinToString()}"
                    )
                    return@launch
                }

                // Add a timeout to the creation process
                val newRideId = kotlinx.coroutines.withTimeout(10000) {
                    repository.createRide(
                        ownerUid = uid,
                        rideName = rideName.trim(),
                        destination = destination.trim(),
                        destLat = destLat,
                        destLng = destLng,
                        invitedUids = inviteResolution.resolvedUids,
                        waypoints = waypoints,
                        isPublic = isPublic
                    )
                }
                
                _currentWaypoints.value = waypoints
                activateRide(newRideId)
                _rideActionState.value = RideActionState.Success(newRideId)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                _rideActionState.value = RideActionState.Error("Connection timeout. Please check your internet.")
            } catch (e: Exception) {
                _rideActionState.value = RideActionState.Error(e.localizedMessage ?: "Unable to start ride")
            }
        }
    }

    fun joinRide(rideId: String) {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            _rideActionState.value = RideActionState.Error("You must be logged in to join a secure ride")
            return
        }
        if (rideId.isBlank()) {
            _rideActionState.value = RideActionState.Error("Ride ID is required")
            return
        }

        viewModelScope.launch {
            _rideActionState.value = RideActionState.Loading
            try {
                when (repository.canJoinRide(rideId.trim(), uid)) {
                    JoinRideCheck.NotFound -> {
                        _rideActionState.value = RideActionState.Error("Ride not found")
                    }
                    JoinRideCheck.NotInvited -> {
                        _rideActionState.value = RideActionState.Error("You are not invited to this ride")
                    }
                    JoinRideCheck.Invited -> {
                        repository.joinRide(rideId.trim(), uid)
                        activateRide(rideId.trim())
                        _rideActionState.value = RideActionState.Success(rideId.trim())
                    }
                    JoinRideCheck.AlreadyMember -> {
                        activateRide(rideId.trim())
                        _rideActionState.value = RideActionState.Success(rideId.trim())
                    }
                }
            } catch (e: Exception) {
                _rideActionState.value = RideActionState.Error(e.localizedMessage ?: "Unable to join ride")
            }
        }
    }

    private fun startLocationTracking(rideId: String) {
        locationJob?.cancel()
        val context = getApplication<Application>()

        // Start foreground service if not already running
        if (com.rideconnect.app.service.RideTrackingService.isServiceRunning.value == false) {
            val serviceIntent = android.content.Intent(context, com.rideconnect.app.service.RideTrackingService::class.java).apply {
                putExtra("RIDE_ID", rideId)
                putExtra("RIDER_ID", riderId)
                putExtra("DISPLAY_NAME", riderName)
                putExtra("PHONE_NUMBER", riderPhoneNumber)
                putExtra("DEST_LAT", _destLat.value)
                putExtra("DEST_LNG", _destLng.value)
                putExtra("TRACKING_MODE", _trackingMode.value.name)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }

        // Bind ViewModel states to the Service's flows for UI consumption
        locationJob = viewModelScope.launch {
            launch {
                com.rideconnect.app.service.RideTrackingService.currentLocation.collect { location ->
                    if (location != null) {
                        _currentLocation.value = LatLng(location.latitude, location.longitude)

                        // Local incremental distance calculation
                        lastLocation?.let { prevLoc ->
                            val distanceMeters = prevLoc.distanceTo(location)
                            _totalDistanceKm.value += (distanceMeters / 1000f)
                        }
                        lastLocation = location

                        // Smart Waypoint Reached detection (within 80 meters)
                        val currentList = _currentWaypoints.value
                        if (currentList.isNotEmpty()) {
                            var updated = false
                            var justReachedWp: com.rideconnect.app.models.Waypoint? = null
                            val results = FloatArray(1)
                            val newList = currentList.map { wp ->
                                if (!wp.isReached && wp.lat != 0.0 && wp.lng != 0.0) {
                                    Location.distanceBetween(
                                        location.latitude, location.longitude,
                                        wp.lat, wp.lng, results
                                    )
                                    if (results[0] <= 80f) {
                                        updated = true
                                        val reached = wp.copy(isReached = true)
                                        justReachedWp = reached
                                        reached
                                    } else wp
                                } else wp
                            }
                            if (updated) {
                                _currentWaypoints.value = newList
                                justReachedWp?.let { reached ->
                                    _recentlyReachedWaypoint.value = reached
                                    com.rideconnect.app.utils.NotificationHelper.showNotification(
                                        context,
                                        "Stop Reached!",
                                        "Arrived at ${reached.name.ifBlank { "Stop" }}"
                                    )
                                    viewModelScope.launch {
                                        try {
                                            repository.updateRideWaypoints(rideId, newList)
                                        } catch (e: Exception) {
                                            FirebaseCrashlytics.getInstance().recordException(e)
                                        }
                                    }
                                    viewModelScope.launch {
                                        delay(8000)
                                        if (_recentlyReachedWaypoint.value?.id == reached.id) {
                                            _recentlyReachedWaypoint.value = null
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            launch {
                com.rideconnect.app.service.RideTrackingService.currentSpeedKmh.collect { speedKmh ->
                    _currentSpeedKmh.value = speedKmh
                    if (speedKmh > topSpeed) {
                        topSpeed = speedKmh
                    }
                }
            }

            launch {
                com.rideconnect.app.service.RideTrackingService.distanceToDestinationKm.collect { dist ->
                    _distanceToDestinationKm.value = dist
                }
            }

            launch {
                com.rideconnect.app.service.RideTrackingService.timeToDestMinutes.collect { eta ->
                    _timeToDestMinutes.value = eta
                }
            }
        }
    }

    private fun observeRiders(rideId: String) {
        notifiedSosRiders.clear()
        ridersJob?.cancel()
        ridersJob = viewModelScope.launch {
            try {
                repository.observeRiders(rideId).collect { ridersList ->
                    val currentUid = auth.currentUser?.uid
                    ridersList.forEach { rider ->
                        if (rider.isSos && rider.id != currentUid && rider.id !in notifiedSosRiders) {
                            notifiedSosRiders.add(rider.id)
                            val context = getApplication<Application>()
                            com.rideconnect.app.utils.NotificationHelper.showNotification(
                                context,
                                "Emergency Alert",
                                "${rider.name} has triggered an SOS emergency!"
                            )
                        }
                    }
                    _riders.value = ridersList
                }
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    private fun observeInvites(rideId: String) {
        invitesJob?.cancel()
        invitesJob = viewModelScope.launch {
            try {
                repository.observeRideInvites(rideId).collect {
                    _rideInvites.value = it
                    _rideInviteLabels.value = repository.resolveInviteLabels(it)
                }
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    private fun observeRideMeta(rideId: String) {
        metaJob?.cancel()
        metaJob = viewModelScope.launch {
            try {
                repository.observeRideMeta(rideId).collect { meta ->
                    meta?.let {
                        _rideOwnerUid.value = it.ownerUid
                        _currentWaypoints.value = it.waypoints
                        _rideDestination.value = it.destination
                        _destLat.value = it.destLat
                        _destLng.value = it.destLng
                    }
                }
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    fun leaveRide() {
        val rideId = _currentRideId.value
        clearActiveRideState(rideIdToLeave = rideId)
    }

    private fun clearActiveRideState(rideIdToLeave: String? = null) {
        val uid = auth.currentUser?.uid
        // Stop foreground service
        val context = getApplication<Application>()
        context.stopService(android.content.Intent(context, com.rideconnect.app.service.RideTrackingService::class.java))

        // Immediately clear service companion flows so restoreActiveRideIfRunning() cannot bounce back
        com.rideconnect.app.service.RideTrackingService.isServiceRunning.value = false
        com.rideconnect.app.service.RideTrackingService.activeRideId.value = null
        com.rideconnect.app.service.RideTrackingService.currentLocation.value = null
        com.rideconnect.app.service.RideTrackingService.currentSpeedKmh.value = 0f
        com.rideconnect.app.service.RideTrackingService.distanceToDestinationKm.value = null
        com.rideconnect.app.service.RideTrackingService.timeToDestMinutes.value = null
        com.rideconnect.app.service.RideTrackingService.bearing.value = 0f

        locationJob?.cancel()
        locationJob = null
        ridersJob?.cancel()
        ridersJob = null
        invitesJob?.cancel()
        invitesJob = null
        metaJob?.cancel()
        metaJob = null
        timerJob?.cancel()
        timerJob = null

        notifiedSosRiders.clear()
        topSpeed = 0f
        rideStartTime = 0L
        lastLocation = null

        _currentRideId.value = null
        _rideOwnerUid.value = null
        _riders.value = emptyList()
        _throttledRiders.value = emptyList()
        _rideInvites.value = emptyList()
        _rideInviteLabels.value = emptyMap()
        _currentWaypoints.value = emptyList()
        _recentlyReachedWaypoint.value = null
        _rideDestination.value = ""
        _destLat.value = 0.0
        _destLng.value = 0.0
        _distanceToDestinationKm.value = null
        _currentSpeedKmh.value = 0f
        _totalDistanceKm.value = 0f
        _rideDurationMillis.value = 0L
        _timeToDestMinutes.value = null
        _followMode.value = FollowMode.FOLLOW_ME
        _rideActionState.value = RideActionState.Idle

        if (!rideIdToLeave.isNullOrBlank() && !uid.isNullOrBlank()) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    repository.removeRiderFromRide(rideIdToLeave, uid)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun dismissReachedWaypointBanner() {
        _recentlyReachedWaypoint.value = null
    }

    fun triggerSos() {
        val rideId = _currentRideId.value ?: return
        if (riderId.isBlank()) {
            _rideActionState.value = RideActionState.Error("You must be logged in to use SOS")
            return
        }
        viewModelScope.launch {
            try {
                repository.triggerSos(rideId, riderId)
            } catch (e: Exception) {
                _rideActionState.value = RideActionState.Error(e.localizedMessage ?: "Unable to broadcast SOS")
            }
        }
    }

    fun sendQuickMessage(text: String) {
        val rideId = _currentRideId.value ?: return
        val uid = riderId
        if (uid.isBlank()) return
        
        viewModelScope.launch {
            val msg = com.rideconnect.app.models.ChatMessage(
                senderUid = uid,
                senderName = riderName,
                text = text,
                timestamp = System.currentTimeMillis()
            )
            repository.sendMessage(rideId, msg)
        }
    }

    fun setFollowMode(mode: FollowMode) {
        _followMode.value = mode
    }

    fun setTrackingMode(mode: com.rideconnect.app.models.TrackingMode) {
        _trackingMode.value = mode
        val rideId = _currentRideId.value
        if (rideId != null) {
            val context = getApplication<Application>()
            val serviceIntent = android.content.Intent(context, com.rideconnect.app.service.RideTrackingService::class.java).apply {
                putExtra("RIDE_ID", rideId)
                putExtra("RIDER_ID", riderId)
                putExtra("DISPLAY_NAME", riderName)
                putExtra("PHONE_NUMBER", riderPhoneNumber)
                putExtra("DEST_LAT", _destLat.value)
                putExtra("DEST_LNG", _destLng.value)
                putExtra("TRACKING_MODE", mode.name)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(serviceIntent)
            } else {
                context.startService(serviceIntent)
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                _rideDurationMillis.value = System.currentTimeMillis() - rideStartTime
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    fun resetRideActionState() {
        _rideActionState.value = RideActionState.Idle
    }

    private fun activateRide(rideId: String) {
        _totalDistanceKm.value = 0f
        _currentSpeedKmh.value = 0f
        topSpeed = 0f
        rideStartTime = System.currentTimeMillis()
        lastLocation = null
        _currentLocation.value = null
        _currentRideId.value = rideId
        startLocationTracking(rideId)
        observeRiders(rideId)
        observeInvites(rideId)
        observeRideMeta(rideId)
        startTimer()
    }

    fun clearLocalHistory() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                rideRecordDao.deleteAll()
            } catch (e: Exception) { FirebaseCrashlytics.getInstance().recordException(e) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        baseLocationJob?.cancel()
        locationJob?.cancel()
        ridersJob?.cancel()
        invitesJob?.cancel()
        metaJob?.cancel()
        timerJob?.cancel()
        profileJob?.cancel()
        localHistoryJob?.cancel()
        historyJob?.cancel()
    }

    fun acceptInvite(invite: com.rideconnect.app.models.PendingRideInvite, onComplete: () -> Unit = {}) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val uid = auth.currentUser?.uid ?: return@launch
            // remove pending invite
            repository.removePendingInvite(uid, invite.rideId)
            // join the ride
            repository.joinRide(invite.rideId, uid)
            activateRide(invite.rideId)
            onComplete()
        }
    }

    fun declineInvite(invite: com.rideconnect.app.models.PendingRideInvite) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val uid = auth.currentUser?.uid ?: return@launch
            repository.removePendingInvite(uid, invite.rideId)
        }
    }
}

enum class FollowMode {
    FOLLOW_ME,
    FOLLOW_LEADER
}

sealed class RideActionState {
    object Idle : RideActionState()
    object Loading : RideActionState()
    data class Success(val rideId: String) : RideActionState()
    data class Error(val message: String) : RideActionState()
}
