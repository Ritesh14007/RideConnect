package com.rideconnect.app.ui

import com.rideconnect.app.ui.theme.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rideconnect.app.viewmodel.RideActionState
import com.rideconnect.app.utils.LocationPermissionGate

private val WaypointListSaver = Saver<MutableState<List<com.rideconnect.app.models.Waypoint>>, String>(
    save = { state ->
        val arr = JSONArray()
        state.value.forEach { wp ->
            arr.put(JSONObject().apply {
                put("id", wp.id)
                put("name", wp.name)
                put("address", wp.address)
                put("lat", wp.lat)
                put("lng", wp.lng)
                put("isReached", wp.isReached)
            })
        }
        arr.toString()
    },
    restore = { jsonStr ->
        val list = try {
            val arr = JSONArray(jsonStr)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        com.rideconnect.app.models.Waypoint(
                            id = obj.optString("id", "WP_$i"),
                            name = obj.optString("name", "Stop"),
                            address = obj.optString("address", ""),
                            lat = obj.optDouble("lat", 0.0),
                            lng = obj.optDouble("lng", 0.0),
                            isReached = obj.optBoolean("isReached", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
        mutableStateOf(list)
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StartRideScreen(
    rideActionState: RideActionState,
    currentLocation: com.google.android.gms.maps.model.LatLng? = null,
    onStart: (rideName: String, destination: String, destLat: Double, destLng: Double, invitedEmails: List<String>, waypoints: List<com.rideconnect.app.models.Waypoint>, isPublic: Boolean) -> Unit,
    onNavigateToLocationSearch: (target: String, waypointName: String?) -> Unit = { _, _ -> },
    onNavigateToMap: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var rideName by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var destLat by rememberSaveable { mutableDoubleStateOf(0.0) }
    var destLng by rememberSaveable { mutableDoubleStateOf(0.0) }
    var invitedMembers by remember { mutableStateOf(emptyList<String>()) }
    var waypoints by rememberSaveable(saver = WaypointListSaver) { mutableStateOf(emptyList<com.rideconnect.app.models.Waypoint>()) }
    var isPublicRide by rememberSaveable { mutableStateOf(true) }

    // Dialog state for stop category / purpose
    val stopCategories = listOf("⛽ Fuel", "☕ Break", "🍽️ Lunch", "🥞 Breakfast", "📍 Regroup", "📸 Photo")
    var showAddStopDialog by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("⛽ Fuel") }
    var customStopName by remember { mutableStateOf("") }

    // Observe result from location search
    val navBackStackEntry = (androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current as? androidx.navigation.NavBackStackEntry)
    val selectedLocation = navBackStackEntry?.savedStateHandle?.get<String>("selected_location")
    val selectedLat = navBackStackEntry?.savedStateHandle?.get<Double>("selected_lat") ?: 0.0
    val selectedLng = navBackStackEntry?.savedStateHandle?.get<Double>("selected_lng") ?: 0.0
    val locationTarget = navBackStackEntry?.savedStateHandle?.get<String>("location_target")

    LaunchedEffect(selectedLocation) {
        if (locationTarget == "destination") {
            selectedLocation?.let {
                destination = it
                destLat = selectedLat
                destLng = selectedLng
                navBackStackEntry?.savedStateHandle?.remove<String>("selected_location")
                navBackStackEntry?.savedStateHandle?.remove<String>("location_target")
            }
        } else if (locationTarget?.startsWith("waypoint_") == true) {
            val backStack = navBackStackEntry
            val name = backStack?.savedStateHandle?.get<String>("waypoint_name")?.ifBlank { "Stop" } ?: "Stop"
            selectedLocation?.let {
                waypoints = waypoints + com.rideconnect.app.models.Waypoint(
                    id = "WP_${System.currentTimeMillis()}_${waypoints.size + 1}",
                    name = name,
                    address = it,
                    lat = selectedLat,
                    lng = selectedLng
                )
                // Clear the state handle so it doesn't trigger again on rotation
                backStack?.savedStateHandle?.remove<String>("selected_location")
                backStack?.savedStateHandle?.remove<String>("location_target")
                backStack?.savedStateHandle?.remove<String>("waypoint_name")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        Text("MISSION BRIEF", color = BrightNeonGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text("START NEW RIDE", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)

        Spacer(modifier = Modifier.height(32.dp))

        // MAP PREVIEW AREA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(SurfaceColor)
        ) {
            // Placeholder map graphics can go here
            Box(modifier = Modifier.fillMaxSize().background(SurfaceContainer))

            // CURRENT LOCATION BADGE
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkBackground.copy(alpha = 0.86f))
                    .border(1.dp, BrightNeonGreen.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(BrightNeonGreen))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "STARTING FROM CURRENT LOCATION",
                    color = BrightNeonGreen,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // RIDE NAME
        Text("RIDE NAME", color = Color.LightGray, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = rideName,
            onValueChange = { rideName = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. Pune Ghats Sprint", color = Color.DarkGray) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SurfaceContainerHigh,
                unfocusedContainerColor = SurfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            shape = RoundedCornerShape(8.dp),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(24.dp))

        // DESTINATION
        Text("DESTINATION", color = Color.LightGray, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = destination,
            onValueChange = { /* Read-only via search */ },
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onNavigateToLocationSearch("destination", null) },
            placeholder = { Text("Search destination...", color = Color.DarkGray) },
            trailingIcon = { Icon(Icons.Default.Search, "Search", tint = Color.DarkGray) },
            enabled = false, // Disable typing, force click
            colors = TextFieldDefaults.colors(
                disabledContainerColor = SurfaceContainerHigh,
                disabledTextColor = Color.White,
                disabledIndicatorColor = Color.Transparent,
                disabledPlaceholderColor = Color.DarkGray
            ),
            shape = RoundedCornerShape(8.dp),
            singleLine = true
        )

        // WAYPOINTS / STOPS LIST
        if (waypoints.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            Text("STOPS & WAYPOINTS (${waypoints.size})", color = BrightNeonGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                waypoints.forEachIndexed { index, wp ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceColor)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(BrightNeonGreen.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${index + 1}", color = BrightNeonGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wp.name.ifBlank { "Stop ${index + 1}" }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (wp.address.isNotBlank()) {
                                Text(wp.address, color = Color.Gray, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                        IconButton(
                            onClick = { waypoints = waypoints.filterIndexed { i, _ -> i != index } },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remove stop", tint = Color.Gray, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        // ADD STOP BUTTON
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainerHigh)
                .clickable {
                    selectedCategory = "⛽ Fuel"
                    customStopName = ""
                    showAddStopDialog = true
                }
                .padding(vertical = 12.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Stop", tint = BrightNeonGreen, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("ADD STOP / WAYPOINT", color = BrightNeonGreen, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // PACE & PRIVACY ROW
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceColor)
                    .padding(16.dp)
            ) {
                val distanceKm = if (currentLocation != null && destLat != 0.0) {
                    val results = FloatArray(1)
                    android.location.Location.distanceBetween(
                        currentLocation.latitude, currentLocation.longitude,
                        destLat, destLng, results
                    )
                    results[0] / 1000f
                } else null

                Column {
                    Icon(Icons.Default.LocationOn, null, tint = Color.LightGray, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("DISTANCE", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(if (distanceKm != null) "%.1f KM".format(distanceKm) else "-- KM", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceColor)
                    .border(
                        width = if (!isPublicRide) 2.dp else 0.dp,
                        color = if (!isPublicRide) WarningAmber else Color.Transparent,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { isPublicRide = !isPublicRide }
                    .padding(16.dp)
            ) {
                Column {
                    Icon(
                        if (isPublicRide) Icons.Default.LockOpen else Icons.Default.Lock,
                        null,
                        tint = if (isPublicRide) Color.LightGray else WarningAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("PRIVACY", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(
                        if (isPublicRide) "Public Ride" else "Invite Only",
                        color = if (isPublicRide) Color.White else WarningAmber,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // PRIVACY TOGGLE
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceColor)
                .border(
                    width = if (!isPublicRide) 1.dp else 0.dp,
                    color = if (!isPublicRide) WarningAmber.copy(alpha = 0.4f) else Color.Transparent,
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("RIDE VISIBILITY", color = Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    if (isPublicRide) "Anyone with Ride ID can join"
                    else "Only invited members can join",
                    color = if (isPublicRide) Color.White else WarningAmber,
                    fontSize = 12.sp
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isPublicRide) "PUBLIC" else "PRIVATE",
                    color = if (isPublicRide) BrightNeonGreen else WarningAmber,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = isPublicRide,
                    onCheckedChange = { isPublicRide = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = BrightNeonGreen,
                        checkedTrackColor = BrightNeonGreen.copy(alpha = 0.5f),
                        uncheckedThumbColor = WarningAmber,
                        uncheckedTrackColor = WarningAmber.copy(alpha = 0.4f)
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // SUCCESS STATE - SHOW RIDE ID
        if (rideActionState is RideActionState.Success) {
            val rideId = rideActionState.rideId

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(SuccessSurface)
                    .border(2.dp, BrightNeonGreen, RoundedCornerShape(24.dp))
                    .padding(24.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ElectricBolt,
                        contentDescription = null,
                        tint = BrightNeonGreen,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "RIDE CREATED SUCCESSFULLY!",
                        color = BrightNeonGreen,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Share this Ride ID with your squad:",
                        color = Color.Gray,
                        fontSize = 12.sp
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Ride ID Display Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(DarkBackground)
                            .border(2.dp, BrightNeonGreen.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(vertical = 20.dp, horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            rideId,
                            color = BrightNeonGreen,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 4.sp,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Copy Button
                        Button(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(rideId))
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceRaised),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, null, tint = BrightNeonGreen, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("COPY", color = BrightNeonGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        // Share Button
                        Button(
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "Join my RideConnect ride!")
                                    putExtra(Intent.EXTRA_TEXT, "Join my group ride on RideConnect!\n\nRide ID: $rideId\n\nTap to join instantly:\nrideconnect://join?code=$rideId")
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Ride ID"))
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = BrightNeonGreen),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("SHARE", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Go to Map Button
                    Button(
                        onClick = { onNavigateToMap() },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = SurfaceRaised),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("GO TO LIVE MAP", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
        if (rideActionState is RideActionState.Error) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(ErrorSurface)
                    .border(1.dp, ErrorRed, RoundedCornerShape(8.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = rideActionState.message,
                    color = ErrorRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // START BUTTON
        LocationPermissionGate(
            onPermissionGranted = {
                onStart(rideName, destination, destLat, destLng, invitedMembers, waypoints, isPublicRide)
            }
        ) { requestPermission ->
            Button(
                onClick = requestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrightNeonGreen),
                shape = RoundedCornerShape(16.dp),
                enabled = rideActionState !is RideActionState.Loading && rideName.isNotBlank() && destination.isNotBlank()
            ) {
                if (rideActionState is RideActionState.Loading) {
                    CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        "BECOME RIDE LEADER & START",
                        color = Color.Black,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.5).sp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(Icons.Default.ElectricBolt, null, tint = Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }

        if (rideName.isBlank() || destination.isBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            val missing = buildList {
                if (rideName.isBlank()) add("ride name")
                if (destination.isBlank()) add("destination")
            }.joinToString(" and ")
            Text(
                "Enter a $missing to start ride",
                color = WarningAmber.copy(alpha = 0.8f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            "BY STARTING THIS RIDE, YOU AGREE TO BE THE PRIMARY NAVIGATOR AND SAFETY LEAD FOR ALL JOINING MEMBERS.",
            color = Color.DarkGray,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 14.sp,
            textAlign = TextAlign.Center,
            letterSpacing = 1.sp,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        }
        Spacer(modifier = Modifier.height(48.dp))
    }

    if (showAddStopDialog) {
        AlertDialog(
            onDismissRequest = { showAddStopDialog = false },
            containerColor = SurfaceColor,
            title = {
                Text(
                    "ADD STOP / WAYPOINT",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "SELECT STOP PURPOSE",
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(stopCategories) { cat ->
                            val isSelected = (selectedCategory == cat && customStopName.isBlank())
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedCategory = cat
                                    customStopName = ""
                                },
                                label = { Text(cat, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BrightNeonGreen,
                                    selectedLabelColor = Color.Black,
                                    containerColor = SurfaceContainerHigh,
                                    labelColor = Color.White
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "OR CUSTOM NAME",
                        color = Color.LightGray,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customStopName,
                        onValueChange = { customStopName = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("e.g. Indian Oil Pump / Cafe", color = Color.DarkGray, fontSize = 12.sp) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = SurfaceContainerHigh,
                            unfocusedContainerColor = SurfaceContainerHigh,
                            focusedIndicatorColor = BrightNeonGreen,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalName = customStopName.trim().ifEmpty { selectedCategory }
                        showAddStopDialog = false
                        onNavigateToLocationSearch("waypoint_${waypoints.size + 1}", finalName)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrightNeonGreen)
                ) {
                    Text("CHOOSE LOCATION", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddStopDialog = false }) {
                    Text("CANCEL", color = Color.Gray, fontSize = 12.sp)
                }
            }
        )
    }
}
