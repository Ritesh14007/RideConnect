package com.rideconnect.app.repository

import android.net.Uri
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.storage.FirebaseStorage
import com.rideconnect.app.models.Rider
import com.rideconnect.app.models.RideMeta
import com.rideconnect.app.models.UserProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

import com.rideconnect.app.models.ChatMessage
import com.rideconnect.app.models.PendingRideInvite

import com.rideconnect.app.models.RideRecord
import com.rideconnect.app.models.Waypoint

class FirebaseRepository {
    private val database = FirebaseDatabase.getInstance().reference
    private val storage = FirebaseStorage.getInstance().reference

    fun observeRideHistory(uid: String): Flow<List<RideRecord>> = callbackFlow {
        val historyRef = database.child("users").child(uid).child("history")
        
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val records = snapshot.children.mapNotNull { it.toRideRecord() }
                    .sortedByDescending { it.date }
                trySend(records)
            }
            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        
        historyRef.addValueEventListener(listener)
        awaitClose { historyRef.removeEventListener(listener) }
    }

    suspend fun saveRideRecord(uid: String, record: RideRecord) {
        val recordRef = database.child("users").child(uid).child("history").push()
        recordRef.setValue(record.copy(id = recordRef.key ?: "")).await()
    }

    fun deleteRideHistory(uid: String) {
        database.child("users").child(uid).child("history").removeValue()
    }

    fun observeChatMessages(rideId: String): Flow<List<ChatMessage>> = callbackFlow {
        val chatRef = database.child("rides").child(rideId).child("chat")
        
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val messages = snapshot.children.mapNotNull { it.getValue(ChatMessage::class.java) }
                    .sortedBy { it.timestamp }
                trySend(messages)
            }
            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        
        chatRef.addValueEventListener(listener)
        awaitClose { chatRef.removeEventListener(listener) }
    }

    suspend fun sendMessage(rideId: String, message: ChatMessage) {
        val chatRef = database.child("rides").child(rideId).child("chat").push()
        chatRef.setValue(message.copy(id = chatRef.key ?: "")).await()
    }

    suspend fun saveChatMessage(rideId: String, message: ChatMessage) {
        database.child("rides").child(rideId).child("chat").child(message.id).setValue(message).await()
    }

    suspend fun uploadProfilePicture(uid: String, imageUri: Uri): String {
        val fileRef = storage.child("profile_pictures/$uid.jpg")
        fileRef.putFile(imageUri).await()
        return fileRef.downloadUrl.await().toString()
    }

    private fun encodeEmail(email: String): String =
        email.trim().lowercase().replace(".", ",")

    fun observeRiders(rideId: String): Flow<List<Rider>> = callbackFlow {
        val ridersRef = database.child("rides").child(rideId).child("riders")
        val ridersMap = LinkedHashMap<String, Rider>()

        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val rider = snapshot.toRider() ?: return
                val key = snapshot.key ?: rider.id
                ridersMap[key] = rider
                trySend(ridersMap.values.toList())
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {
                val rider = snapshot.toRider() ?: return
                val key = snapshot.key ?: rider.id
                ridersMap[key] = rider
                trySend(ridersMap.values.toList())
            }

            override fun onChildRemoved(snapshot: DataSnapshot) {
                val key = snapshot.key ?: return
                if (ridersMap.remove(key) != null) {
                    trySend(ridersMap.values.toList())
                }
            }

            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        ridersRef.addChildEventListener(listener)
        awaitClose { ridersRef.removeEventListener(listener) }
    }

    fun observeRideInvites(rideId: String): Flow<List<String>> = callbackFlow {
        val invitesRef = database.child("rides").child(rideId).child("invites")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val inviteUids = snapshot.children.mapNotNull { child ->
                    child.key?.takeIf { child.getValue(Boolean::class.java) == true }
                }
                trySend(inviteUids)
            }

            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }

        invitesRef.addValueEventListener(listener)
        awaitClose { invitesRef.removeEventListener(listener) }
    }

    suspend fun resolveInviteLabels(inviteUids: List<String>): Map<String, String> {
        val labels = mutableMapOf<String, String>()
        inviteUids
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { uid ->
                val userSnapshot = database.child("users").child(uid).get().await()
                val profile = userSnapshot.toUserProfile()
                val label = when {
                    !profile?.displayName.isNullOrBlank() && profile!!.displayName != "Rider" -> profile.displayName
                    !profile?.email.isNullOrBlank() -> profile!!.email
                    else -> uid
                }
                labels[uid] = label
            }
        return labels
    }

    suspend fun createRide(
        ownerUid: String,
        rideName: String,
        destination: String,
        destLat: Double,
        destLng: Double,
        invitedUids: List<String>,
        waypoints: List<com.rideconnect.app.models.Waypoint> = emptyList(),
        isPublic: Boolean = true
    ): String {
        val rideId = java.util.UUID.randomUUID().toString().substring(0, 6).uppercase()
        val rideRef = database.child("rides").child(rideId)
        val waypointMaps = waypoints.map { wp ->
            mapOf(
                "id" to wp.id,
                "name" to wp.name,
                "address" to wp.address,
                "lat" to wp.lat,
                "lng" to wp.lng,
                "isReached" to wp.isReached
            )
        }
        val metaMap = mapOf(
            "ownerUid" to ownerUid,
            "name" to rideName,
            "destination" to destination,
            "destLat" to destLat,
            "destLng" to destLng,
            "createdAt" to System.currentTimeMillis(),
            "status" to "active",
            "waypoints" to waypointMaps,
            "isPublic" to isPublic
        )

        // Step 1: Write meta first so security rules see ownerUid in root.child('rides/$rideId/meta')
        rideRef.child("meta").setValue(metaMap).await()

        // Step 2: Add owner to members and invited users to invites
        val validInvitedUids = invitedUids
            .filter { it.isNotBlank() && it != ownerUid }
            .distinct()
        val updates = mutableMapOf<String, Any>(
            "members/$ownerUid" to true
        )
        validInvitedUids.forEach { invitedUid ->
            updates["invites/$invitedUid"] = true
        }
        rideRef.updateChildren(updates).await()

        // Step 3: Add pending invites to each invitee's personal inbox
        validInvitedUids.forEach { invitedUid ->
            database.child("userInvites").child(invitedUid).child(rideId).setValue(
                mapOf("rideName" to rideName, "ownerUid" to ownerUid, "rideId" to rideId)
            ).await()
        }
        return rideId
    }

    /** Observe all pending ride invites for a user (shown on Home screen) */
    fun observeUserPendingInvites(uid: String): Flow<List<PendingRideInvite>> = callbackFlow {
        val ref = database.child("userInvites").child(uid)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val invites = snapshot.children.mapNotNull { child ->
                    val rideId   = child.child("rideId").getValue(String::class.java) ?: return@mapNotNull null
                    val rideName = child.child("rideName").getValue(String::class.java) ?: "Unknown Ride"
                    val ownerUid = child.child("ownerUid").getValue(String::class.java) ?: ""
                    PendingRideInvite(rideId = rideId, rideName = rideName, ownerUid = ownerUid)
                }
                trySend(invites)
            }
            override fun onCancelled(error: DatabaseError) { close(error.toException()) }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    /** Remove a pending invite after user accepts or declines */
    suspend fun removePendingInvite(uid: String, rideId: String) {
        database.child("userInvites").child(uid).child(rideId).removeValue().await()
    }

    suspend fun resolveInviteEmails(inviteEmails: List<String>): InviteResolutionResult {
        val resolvedUids = mutableListOf<String>()
        val missingEmails = mutableListOf<String>()

        inviteEmails
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { email ->
                val uid = database.child("emailIndex").child(encodeEmail(email)).get().await().getValue(String::class.java)
                if (uid.isNullOrBlank()) {
                    missingEmails += email
                } else {
                    resolvedUids += uid
                }
            }

        return InviteResolutionResult(
            resolvedUids = resolvedUids.distinct(),
            missingEmails = missingEmails
        )
    }

    suspend fun canJoinRide(rideId: String, uid: String): JoinRideCheck {
        val rideRef = database.child("rides").child(rideId)
        val metaSnapshot = try {
            rideRef.child("meta").get().await()
        } catch (e: Exception) {
            if (e is com.google.firebase.database.DatabaseException ||
                e.message?.contains("Permission denied", ignoreCase = true) == true
            ) {
                // Private rides deny meta reads for non-invited users
                return JoinRideCheck.NotInvited
            }
            throw e
        }
        if (!metaSnapshot.exists()) {
            return JoinRideCheck.NotFound
        }

        val isMember = rideRef.child("members").child(uid).get().await().getValue(Boolean::class.java) == true
        if (isMember) {
            return JoinRideCheck.AlreadyMember
        }

        // Check if ride is public - anyone can join public rides (support both isPublic & legacy public key)
        val isPublicValue = metaSnapshot.child("isPublic").getValue(Boolean::class.java)
            ?: metaSnapshot.child("public").getValue(Boolean::class.java)
        val isPublic = isPublicValue != false
        if (isPublic) {
            return JoinRideCheck.Invited // Allow anyone to join public rides
        }

        // For private rides, check if user is pre-invited
        val isInvited = rideRef.child("invites").child(uid).get().await().getValue(Boolean::class.java) == true
        return if (isInvited) JoinRideCheck.Invited else JoinRideCheck.NotInvited
    }

    suspend fun joinRide(rideId: String, uid: String) {
        val rideRef = database.child("rides").child(rideId)
        rideRef.child("members").child(uid).setValue(true).await()
    }

    suspend fun updateRiderLocation(
        rideId: String,
        riderId: String,
        lat: Double,
        lng: Double,
        isSos: Boolean = false,
        displayName: String = "Rider",
        phoneNumber: String = "",
        speedKmh: Double = 0.0,
        bearing: Double = 0.0
    ) {
        val riderRef = database.child("rides").child(rideId).child("riders").child(riderId)
        val update = mapOf(
            "id" to riderId,
            "name" to displayName,
            "phoneNumber" to phoneNumber,
            "lat" to lat,
            "lng" to lng,
            "isSos" to isSos,
            "speedKmh" to speedKmh,
            "bearing" to bearing,
            "lastUpdated" to System.currentTimeMillis()
        )
        riderRef.updateChildren(update).await()
    }

    suspend fun triggerSos(rideId: String, riderId: String) {
        val riderRef = database.child("rides").child(rideId).child("riders").child(riderId)
        val exists = riderRef.get().await().exists()
        if (exists) {
            riderRef.child("isSos").setValue(true).await()
        } else {
            val fallback = mapOf(
                "id" to riderId,
                "name" to "Rider",
                "phoneNumber" to "",
                "lat" to 0.0,
                "lng" to 0.0,
                "isSos" to true,
                "speedKmh" to 0.0,
                "bearing" to 0.0,
                "lastUpdated" to System.currentTimeMillis()
            )
            riderRef.updateChildren(fallback).await()
        }
    }

    suspend fun removeRiderFromRide(rideId: String, riderId: String) {
        database.child("rides").child(rideId).child("riders").child(riderId).removeValue().await()
    }

    fun observeUserProfile(uid: String, email: String? = null): Flow<UserProfile?> = callbackFlow {
        val userRef = database.child("users").child(uid)
        
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.exists()) {
                    val profile = snapshot.toUserProfile()
                    val normalizedEmail = email?.trim()?.lowercase().orEmpty()
                    if (profile != null && normalizedEmail.isNotBlank() && profile.email != normalizedEmail) {
                        val syncedProfile = profile.copy(email = normalizedEmail)
                        updateUserProfile(syncedProfile)
                        trySend(syncedProfile)
                    } else {
                        trySend(profile)
                    }
                } else {
                    // Create default if not exists
                    val defaultProfile = UserProfile(
                        uid = uid,
                        email = email?.trim()?.lowercase().orEmpty()
                    )
                    updateUserProfile(defaultProfile)
                    trySend(defaultProfile)
                }
            }
            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        
        userRef.addValueEventListener(listener)
        awaitClose { userRef.removeEventListener(listener) }
    }

    fun updateUserProfile(profile: UserProfile) {
        val userRef = database.child("users").child(profile.uid)
        val normalizedEmail = profile.email.trim().lowercase()
        userRef.setValue(profile.copy(email = normalizedEmail))
        if (normalizedEmail.isNotBlank()) {
            database.child("emailIndex").child(encodeEmail(normalizedEmail)).setValue(profile.uid)
        }
    }

    fun observeRideMeta(rideId: String): Flow<RideMeta?> = callbackFlow {
        val metaRef = database.child("rides").child(rideId).child("meta")
        
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                trySend(snapshot.toRideMeta())
            }
            override fun onCancelled(error: DatabaseError) {
                close(error.toException())
            }
        }
        
        metaRef.addValueEventListener(listener)
        awaitClose { metaRef.removeEventListener(listener) }
    }

    suspend fun updateRideWaypoints(rideId: String, waypoints: List<com.rideconnect.app.models.Waypoint>) {
        val waypointMaps = waypoints.map { wp ->
            mapOf(
                "id" to wp.id,
                "name" to wp.name,
                "address" to wp.address,
                "lat" to wp.lat,
                "lng" to wp.lng,
                "isReached" to wp.isReached
            )
        }
        database.child("rides").child(rideId).child("meta").child("waypoints").setValue(waypointMaps).await()
    }
}

data class InviteResolutionResult(
    val resolvedUids: List<String>,
    val missingEmails: List<String>
)

sealed class JoinRideCheck {
    object NotFound : JoinRideCheck()
    object NotInvited : JoinRideCheck()
    object Invited : JoinRideCheck()
    object AlreadyMember : JoinRideCheck()
}

private fun DataSnapshot.asDouble(childName: String, defaultValue: Double = 0.0): Double {
    val value = child(childName).value ?: return defaultValue
    return when (value) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull() ?: defaultValue
        else -> defaultValue
    }
}

private fun DataSnapshot.toWaypoint(): Waypoint? {
    val id = child("id").getValue(String::class.java) ?: key ?: return null
    val name = child("name").getValue(String::class.java) ?: ""
    val address = child("address").getValue(String::class.java) ?: ""
    val lat = asDouble("lat")
    val lng = asDouble("lng")
    val isReached = child("isReached").getValue(Boolean::class.java)
        ?: child("reached").getValue(Boolean::class.java)
        ?: false
    return Waypoint(id, name, address, lat, lng, isReached)
}

private fun DataSnapshot.toRider(): Rider? {
    val id = child("id").getValue(String::class.java) ?: key ?: return null
    val name = child("name").getValue(String::class.java) ?: ""
    val phoneNumber = child("phoneNumber").getValue(String::class.java) ?: ""
    val lat = asDouble("lat")
    val lng = asDouble("lng")
    val isSos = child("isSos").getValue(Boolean::class.java) ?: false
    val speedKmh = asDouble("speedKmh")
    val bearing = asDouble("bearing")
    val lastUpdated = child("lastUpdated").getValue(Long::class.java) ?: 0L
    return Rider(id, name, phoneNumber, lat, lng, isSos, speedKmh, bearing, lastUpdated)
}

private fun DataSnapshot.toRideRecord(): RideRecord? {
    val id = child("id").getValue(String::class.java) ?: key ?: return null
    val name = child("name").getValue(String::class.java) ?: ""
    val date = child("date").getValue(Long::class.java) ?: 0L
    val distanceKm = asDouble("distanceKm")
    val topSpeedKmh = asDouble("topSpeedKmh")
    val avgSpeedKmh = asDouble("avgSpeedKmh")
    val durationMinutes = child("durationMinutes").getValue(Int::class.java) ?: 0
    val destination = child("destination").getValue(String::class.java) ?: ""
    val waypoints = child("waypoints").children.mapNotNull { it.toWaypoint() }
    return RideRecord(id, name, date, distanceKm, topSpeedKmh, avgSpeedKmh, durationMinutes, destination, waypoints)
}

private fun DataSnapshot.toRideMeta(): RideMeta? {
    if (!exists()) return null
    val ownerUid = child("ownerUid").getValue(String::class.java) ?: ""
    val name = child("name").getValue(String::class.java) ?: ""
    val destination = child("destination").getValue(String::class.java) ?: ""
    val destLat = asDouble("destLat")
    val destLng = asDouble("destLng")
    val createdAt = child("createdAt").getValue(Long::class.java) ?: 0L
    val status = child("status").getValue(String::class.java) ?: "active"
    val waypoints = child("waypoints").children.mapNotNull { it.toWaypoint() }
    val isPublic = child("isPublic").getValue(Boolean::class.java)
        ?: child("public").getValue(Boolean::class.java)
        ?: true
    return RideMeta(ownerUid, name, destination, destLat, destLng, createdAt, status, waypoints, isPublic)
}

private fun DataSnapshot.toUserProfile(): UserProfile? {
    val uid = child("uid").getValue(String::class.java) ?: key ?: return null
    val email = child("email").getValue(String::class.java) ?: ""
    val displayName = child("displayName").getValue(String::class.java) ?: "Rider"
    val memberSince = child("memberSince").getValue(Long::class.java) ?: 0L
    val category = child("category").getValue(String::class.java) ?: "AMATEUR"
    val totalDistanceKm = asDouble("totalDistanceKm")
    val monthlyElevationGain = asDouble("monthlyElevationGain")
    val averageSpeedKmh = asDouble("averageSpeedKmh")
    val autoPauseEnabled = child("autoPauseEnabled").getValue(Boolean::class.java) ?: true
    val isMetric = child("isMetric").getValue(Boolean::class.java) ?: true
    val mapStyleDarkMode = child("mapStyleDarkMode").getValue(Boolean::class.java) ?: true
    val pushAlertsEnabled = child("pushAlertsEnabled").getValue(Boolean::class.java) ?: false
    val groupMessagesEnabled = child("groupMessagesEnabled").getValue(Boolean::class.java) ?: true
    val sosAlertsEnabled = child("sosAlertsEnabled").getValue(Boolean::class.java) ?: true
    val gearTitle = child("gearTitle").getValue(String::class.java) ?: "Standard Road Bike"
    val gearSubtitle = child("gearSubtitle").getValue(String::class.java) ?: "Aluminum Frame"
    val phoneNumber = child("phoneNumber").getValue(String::class.java) ?: ""
    val gender = child("gender").getValue(String::class.java) ?: "Not Specified"
    val bloodGroup = child("bloodGroup").getValue(String::class.java) ?: "Not Specified"
    val dob = child("dob").getValue(String::class.java) ?: ""
    val location = child("location").getValue(String::class.java) ?: ""
    val riderId = child("riderId").getValue(String::class.java) ?: ""
    val profilePictureUrl = child("profilePictureUrl").getValue(String::class.java) ?: ""
    
    return UserProfile(
        uid = uid,
        email = email,
        displayName = displayName,
        memberSince = memberSince,
        category = category,
        totalDistanceKm = totalDistanceKm,
        monthlyElevationGain = monthlyElevationGain,
        averageSpeedKmh = averageSpeedKmh,
        autoPauseEnabled = autoPauseEnabled,
        isMetric = isMetric,
        mapStyleDarkMode = mapStyleDarkMode,
        pushAlertsEnabled = pushAlertsEnabled,
        groupMessagesEnabled = groupMessagesEnabled,
        sosAlertsEnabled = sosAlertsEnabled,
        gearTitle = gearTitle,
        gearSubtitle = gearSubtitle,
        phoneNumber = phoneNumber,
        gender = gender,
        bloodGroup = bloodGroup,
        dob = dob,
        location = location,
        riderId = riderId,
        profilePictureUrl = profilePictureUrl
    )
}
