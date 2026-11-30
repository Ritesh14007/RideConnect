package com.rideconnect.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.maps.model.LatLng
import com.mapbox.maps.MapView
import com.mapbox.maps.Style
import com.mapbox.maps.CameraOptions
import com.mapbox.maps.plugin.gestures.gestures
import com.mapbox.maps.plugin.gestures.OnMoveListener
import com.mapbox.maps.plugin.gestures.OnScaleListener
import com.mapbox.android.gestures.MoveGestureDetector
import com.mapbox.android.gestures.StandardScaleGestureDetector
import com.mapbox.maps.plugin.animation.camera
import com.mapbox.maps.plugin.animation.MapAnimationOptions
import com.mapbox.geojson.Point
import com.mapbox.geojson.LineString
import com.mapbox.geojson.Feature
import com.mapbox.geojson.FeatureCollection
import com.mapbox.maps.extension.style.sources.generated.geoJsonSource
import com.mapbox.maps.extension.style.layers.generated.lineLayer
import com.mapbox.maps.extension.style.layers.generated.symbolLayer
import com.mapbox.maps.extension.style.sources.getSourceAs
import com.mapbox.maps.extension.style.sources.generated.GeoJsonSource
import com.mapbox.maps.extension.style.layers.properties.generated.LineCap
import com.mapbox.maps.extension.style.layers.properties.generated.LineJoin
import com.mapbox.maps.extension.style.layers.properties.generated.IconRotationAlignment
import com.mapbox.maps.extension.style.sources.getSource
import com.mapbox.maps.extension.style.layers.getLayer
import com.mapbox.maps.extension.style.sources.addSource
import com.mapbox.maps.extension.style.layers.addLayer
import com.mapbox.maps.extension.style.expressions.generated.Expression.Companion.get
import com.rideconnect.app.R
import com.rideconnect.app.models.Rider
import com.rideconnect.app.ui.theme.*
import com.rideconnect.app.viewmodel.FollowMode
import com.rideconnect.app.viewmodel.RideViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.util.concurrent.TimeUnit

// Distinct colors per rider slot
private val riderPalette = listOf(
    AccentOrange,
    AccentOrangeLight,
    AccentOrangeDark,
    ErrorRed,
    WarningAmber,
    TextOnSurfaceVariant
)

private fun initials(name: String): String {
    val parts = name.trim().split(" ").filter { it.isNotEmpty() }
    return if (parts.size >= 2) "${parts[0].first()}${parts[1].first()}".uppercase()
    else name.take(2).uppercase()
}

// Determine rider's live status from Firebase data
private fun riderStatus(rider: Rider): String {
    val nowMs = System.currentTimeMillis()
    val staleMs = 60_000L
    return when {
        rider.isSos                         -> "SOS"
        nowMs - rider.lastUpdated > staleMs -> "OFFLINE"
        rider.speedKmh > 1f                 -> "MOVING"
        else                                -> "STOPPED"
    }
}

private fun statusColor(status: String) = when (status) {
    "MOVING"  -> BrightNeonGreen
    "STOPPED" -> WarningAmber
    "SOS"     -> ErrorRed
    else      -> TextMuted
}

private fun statusBg(status: String) = when (status) {
    "MOVING"  -> SuccessSurface
    "STOPPED" -> WarningAmber.copy(alpha = 0.18f)
    "SOS"     -> ErrorSurface
    else      -> SurfaceContainer
}

private fun launchDialer(context: Context, rider: Rider) {
    val phoneNumber = rider.phoneNumber.trim()
    if (phoneNumber.isBlank()) {
        Toast.makeText(context, "${rider.name} has not added a phone number", Toast.LENGTH_SHORT).show()
        return
    }

    try {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phoneNumber)}"))
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Unable to open phone dialer", Toast.LENGTH_SHORT).show()
    }
}

private fun formatDuration(millis: Long): String {
    val hours = TimeUnit.MILLISECONDS.toHours(millis)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60
    val seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60
    return if (hours > 0) {
        "%02d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

private fun calculateDistance(loc1: LatLng?, loc2: LatLng): Float {
    if (loc1 == null) return 0f
    val results = FloatArray(1)
    android.location.Location.distanceBetween(loc1.latitude, loc1.longitude, loc2.latitude, loc2.longitude, results)
    return results[0] / 1000f // to km
}

private fun loadAndCleanBikeBitmap(context: Context, resId: Int, sizePx: Int = 72): Bitmap? {
    val drawable = androidx.core.content.ContextCompat.getDrawable(context, resId) ?: return null
    val srcBitmap = Bitmap.createBitmap(
        drawable.intrinsicWidth.takeIf { it > 0 } ?: 128,
        drawable.intrinsicHeight.takeIf { it > 0 } ?: 128,
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(srcBitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)

    val scaled = Bitmap.createScaledBitmap(srcBitmap, sizePx, sizePx, true)
    if (srcBitmap != scaled && !srcBitmap.isRecycled) {
        srcBitmap.recycle()
    }

    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)

    for (i in pixels.indices) {
        val p = pixels[i]
        val r = (p shr 16) and 0xff
        val g = (p shr 8) and 0xff
        val b = p and 0xff
        if (r < 25 && g < 25 && b < 25) {
            pixels[i] = 0 // Transparent
        }
    }

    val finalBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    finalBitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled != finalBitmap && !scaled.isRecycled) {
        scaled.recycle()
    }
    return finalBitmap
}

private fun createMarkerBitmap(color: Color, sizePx: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint().apply {
        this.color = color.toArgb()
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 3f, paint)
    paint.apply {
        this.color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    canvas.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 3f, paint)
    return bitmap
}

/** Waypoint dot (white center with navy blue border, matching Google Maps navigation) */
private fun createWaypointDotBitmap(sizePx: Int = 32): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = sizePx / 2f
    val radius = sizePx * 0.38f

    // Outer border (Dark Navy Blue)
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#0D47A1")
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.14f
    }
    // Inner fill (White)
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(center, center, radius, fillPaint)
    canvas.drawCircle(center, center, radius, borderPaint)
    return bitmap
}

/** Reached Waypoint Pin (Neon Green circle with white border & dark checkmark) */
private fun createReachedWaypointBitmap(sizePx: Int = 36): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = sizePx / 2f
    val radius = sizePx * 0.42f

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#00E676")
        style = Paint.Style.FILL
    }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.10f
    }
    val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.12f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    canvas.drawCircle(center, center, radius, fillPaint)
    canvas.drawCircle(center, center, radius, borderPaint)

    val path = android.graphics.Path().apply {
        moveTo(sizePx * 0.30f, sizePx * 0.52f)
        lineTo(sizePx * 0.45f, sizePx * 0.66f)
        lineTo(sizePx * 0.72f, sizePx * 0.36f)
    }
    canvas.drawPath(path, checkPaint)
    return bitmap
}

/** Prominent Destination Pin (Red circle with white border & white center) */
private fun createDestinationPinBitmap(sizePx: Int = 48): Bitmap {
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = sizePx / 2f
    val outerRadius = sizePx * 0.40f
    val innerRadius = sizePx * 0.16f

    // Red fill
    val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.parseColor("#EA4335")
        style = Paint.Style.FILL
    }
    canvas.drawCircle(center, center, outerRadius, redPaint)

    // White border
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.08f
    }
    canvas.drawCircle(center, center, outerRadius, borderPaint)

    // White inner dot
    val whiteDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(center, center, innerRadius, whiteDotPaint)

    return bitmap
}

data class NavigationStep(
    val instruction: String,
    val streetName: String,
    val distanceMeters: Double,
    val maneuverType: String = "straight",
    val maneuverModifier: String = ""
)

data class RouteResult(
    val points: List<LatLng> = emptyList(),
    val steps: List<NavigationStep> = emptyList(),
    val durationSeconds: Double = 0.0,
    val distanceMeters: Double = 0.0
)

/** Fetch turn-by-turn routing coordinates & steps via Mapbox Directions API with OSRM fallback */
private suspend fun fetchRouteData(
    origin: LatLng,
    destLat: Double,
    destLng: Double,
    waypoints: List<com.rideconnect.app.models.Waypoint>
): RouteResult = withContext(Dispatchers.IO) {
    try {
        val coordsList = mutableListOf<LatLng>()
        coordsList.add(origin)
        waypoints.filter { !it.isReached }.forEach { coordsList.add(LatLng(it.lat, it.lng)) }
        coordsList.add(LatLng(destLat, destLng))

        val coordsString = coordsList.joinToString(";") { "${it.longitude},${it.latitude}" }
        val token = com.mapbox.common.MapboxOptions.accessToken

        val urlsToTry = buildList {
            if (token.startsWith("pk.")) {
                add("https://api.mapbox.com/directions/v5/mapbox/driving/$coordsString?geometries=geojson&overview=full&steps=true&access_token=$token")
            }
            add("https://router.project-osrm.org/route/v1/driving/$coordsString?overview=full&geometries=geojson&steps=true")
        }

        for (urlString in urlsToTry) {
            try {
                val conn = (URL(urlString).openConnection() as java.net.HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "RideConnect-Android/1.0")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val routes = json.optJSONArray("routes")
                    if (routes != null && routes.length() > 0) {
                        val route = routes.getJSONObject(0)
                        val geometry = route.getJSONObject("geometry")
                        val coordinates = geometry.getJSONArray("coordinates")
                        val points = mutableListOf<LatLng>()
                        for (i in 0 until coordinates.length()) {
                            val pt = coordinates.getJSONArray(i)
                            points.add(LatLng(pt.getDouble(1), pt.getDouble(0)))
                        }

                        // Parse steps for turn-by-turn navigation banner
                        val steps = mutableListOf<NavigationStep>()
                        val legs = route.optJSONArray("legs")
                        if (legs != null) {
                            for (l in 0 until legs.length()) {
                                val leg = legs.getJSONObject(l)
                                val legSteps = leg.optJSONArray("steps") ?: continue
                                for (s in 0 until legSteps.length()) {
                                    val stepObj = legSteps.getJSONObject(s)
                                    val name = stepObj.optString("name", "")
                                    val distance = stepObj.optDouble("distance", 0.0)
                                    val maneuver = stepObj.optJSONObject("maneuver")
                                    val type = maneuver?.optString("type", "straight") ?: "straight"
                                    val modifier = maneuver?.optString("modifier", "") ?: ""
                                    val instruction = maneuver?.optString("instruction", "")
                                        .takeIf { !it.isNullOrBlank() }
                                        ?: buildDefaultInstruction(type, modifier, name)

                                    steps.add(
                                        NavigationStep(
                                            instruction = instruction,
                                            streetName = name,
                                            distanceMeters = distance,
                                            maneuverType = type,
                                            maneuverModifier = modifier
                                        )
                                    )
                                }
                            }
                        }

                        val durationSec = route.optDouble("duration", 0.0)
                        val distanceM = route.optDouble("distance", 0.0)
                        if (points.size >= 2) {
                            return@withContext RouteResult(
                                points = points,
                                steps = steps,
                                durationSeconds = durationSec,
                                distanceMeters = distanceM
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w("MapScreen", "Failed route attempt: $urlString", e)
            }
        }
        RouteResult()
    } catch (e: Exception) {
        android.util.Log.e("MapScreen", "Error in fetchRouteData", e)
        RouteResult()
    }
}

private fun buildDefaultInstruction(type: String, modifier: String, streetName: String): String {
    val action = when {
        modifier.contains("slight left", true) -> "Bear left"
        modifier.contains("slight right", true) -> "Bear right"
        modifier.contains("sharp left", true) -> "Sharp left"
        modifier.contains("sharp right", true) -> "Sharp right"
        modifier.contains("left", true) -> "Turn left"
        modifier.contains("right", true) -> "Turn right"
        modifier.contains("uturn", true) -> "Make a U-turn"
        type.contains("roundabout", true) -> "Enter roundabout"
        type.contains("arrive", true) -> "Arrive at destination"
        else -> "Head straight"
    }
    return if (streetName.isNotBlank()) "$action onto $streetName" else action
}

private fun updateMapData(
    style: Style,
    routePoints: List<LatLng>,
    destLat: Double,
    destLng: Double,
    waypoints: List<com.rideconnect.app.models.Waypoint>,
    riders: List<Rider>,
    myId: String,
    leaderUid: String?
) {
    // 1. Route (Safe handling with FeatureCollection fallback to avoid LineString crash)
    val routeSource = style.getSourceAs<GeoJsonSource>("route-source")
    if (routePoints.size >= 2) {
        val lineString = LineString.fromLngLats(routePoints.map { Point.fromLngLat(it.longitude, it.latitude) })
        routeSource?.feature(Feature.fromGeometry(lineString))
    } else {
        routeSource?.featureCollection(FeatureCollection.fromFeatures(emptyList()))
    }

    // 2. Destination
    val destSource = style.getSourceAs<GeoJsonSource>("dest-source")
    if (destLat != 0.0 && destLng != 0.0) {
        val destPoint = Point.fromLngLat(destLng, destLat)
        destSource?.feature(Feature.fromGeometry(destPoint))
    } else {
        destSource?.featureCollection(FeatureCollection.fromFeatures(emptyList()))
    }

    // 3. Waypoints
    val waypointsSource = style.getSourceAs<GeoJsonSource>("waypoints-source")
    val waypointFeatures = waypoints.map { wp ->
        Feature.fromGeometry(Point.fromLngLat(wp.lng, wp.lat)).apply {
            addStringProperty("name", wp.name)
            addStringProperty("displayName", if (wp.isReached) "✓ ${wp.name}" else wp.name)
            addStringProperty("iconName", if (wp.isReached) "waypoint-reached-icon" else "waypoint-icon")
            addBooleanProperty("isReached", wp.isReached)
        }
    }
    waypointsSource?.featureCollection(FeatureCollection.fromFeatures(waypointFeatures))

    // 4. Riders
    val ridersSource = style.getSourceAs<GeoJsonSource>("riders-source")
    val riderFeatures = riders.map { rider ->
        val isMe = rider.id == myId
        val isLeader = !leaderUid.isNullOrBlank() && rider.id == leaderUid
        val displayName = rider.name.ifBlank { "Rider" }
        val mapLabel = when {
            rider.isSos -> "🚨 $displayName SOS"
            isMe && isLeader -> "👑 YOU"
            isMe -> "YOU"
            isLeader -> "👑 $displayName"
            else -> displayName
        }
        val labelColor = when {
            rider.isSos -> "#FF5252"
            isMe -> "#00E676"
            isLeader -> "#FFC107"
            else -> "#FFFFFF"
        }
        Feature.fromGeometry(Point.fromLngLat(rider.lng, rider.lat)).apply {
            addStringProperty("name", displayName)
            addStringProperty("label", mapLabel)
            addStringProperty("labelColor", labelColor)
            addNumberProperty("bearing", rider.bearing.toDouble())
            addStringProperty("status", riderStatus(rider))
            addBooleanProperty("isMe", isMe)
            addBooleanProperty("isSos", rider.isSos)
        }
    }
    ridersSource?.featureCollection(FeatureCollection.fromFeatures(riderFeatures))
}

private fun setupMapStyle(context: Context, style: Style) {
    // 1. Add images for icons
    val vehicleBitmap = loadAndCleanBikeBitmap(context, R.drawable.map_vehicle_marker, 72)
    if (vehicleBitmap != null) {
        style.addImage("vehicle-icon", vehicleBitmap)
    }
    val destBitmap = createDestinationPinBitmap(48)
    style.addImage("dest-icon", destBitmap)
    val waypointBitmap = createWaypointDotBitmap(32)
    style.addImage("waypoint-icon", waypointBitmap)
    val reachedWaypointBitmap = createReachedWaypointBitmap(36)
    style.addImage("waypoint-reached-icon", reachedWaypointBitmap)

    // 2. Add Route Source & LineLayers (Google Maps Navigation Blue styling)
    if (style.getSource("route-source") == null) {
        style.addSource(
            geoJsonSource("route-source") {
                featureCollection(FeatureCollection.fromFeatures(emptyList()))
            }
        )
    }
    // Route Casing (Darker Navy Blue outline)
    if (style.getLayer("route-casing-layer") == null) {
        style.addLayer(
            lineLayer("route-casing-layer", "route-source") {
                lineColor(android.graphics.Color.parseColor("#0D47A1"))
                lineWidth(10.0)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
    }
    // Route Core (Vibrant Navigation Blue #2979FF)
    if (style.getLayer("route-layer") == null) {
        style.addLayer(
            lineLayer("route-layer", "route-source") {
                lineColor(android.graphics.Color.parseColor("#2979FF"))
                lineWidth(6.0)
                lineCap(LineCap.ROUND)
                lineJoin(LineJoin.ROUND)
            }
        )
    }

    // 3. Add Destination Source & SymbolLayer
    if (style.getSource("dest-source") == null) {
        style.addSource(
            geoJsonSource("dest-source") {
                featureCollection(FeatureCollection.fromFeatures(emptyList()))
            }
        )
    }
    if (style.getLayer("dest-layer") == null) {
        style.addLayer(
            symbolLayer("dest-layer", "dest-source") {
                iconImage("dest-icon")
                iconAllowOverlap(true)
                iconIgnorePlacement(true)
            }
        )
    }

    // 4. Add Waypoints Source & SymbolLayer
    if (style.getSource("waypoints-source") == null) {
        style.addSource(
            geoJsonSource("waypoints-source") {
                featureCollection(FeatureCollection.fromFeatures(emptyList()))
            }
        )
    }
    if (style.getLayer("waypoints-layer") == null) {
        style.addLayer(
            symbolLayer("waypoints-layer", "waypoints-source") {
                iconImage(get("iconName"))
                iconAllowOverlap(true)
                iconIgnorePlacement(true)
                textField(get("displayName"))
                textSize(11.0)
                textColor(android.graphics.Color.WHITE)
                textHaloColor(android.graphics.Color.BLACK)
                textHaloWidth(2.0)
                textOffset(listOf(0.0, 1.4))
            }
        )
    }

    // 5. Add Riders Source & SymbolLayer
    if (style.getSource("riders-source") == null) {
        style.addSource(
            geoJsonSource("riders-source") {
                featureCollection(FeatureCollection.fromFeatures(emptyList()))
            }
        )
    }
    if (style.getLayer("riders-layer") == null) {
        style.addLayer(
            symbolLayer("riders-layer", "riders-source") {
                iconImage("vehicle-icon")
                iconRotate(get("bearing"))
                iconRotationAlignment(IconRotationAlignment.MAP)
                iconAllowOverlap(true)
                iconIgnorePlacement(true)
                textField(get("label"))
                textSize(11.5)
                textColor(get("labelColor"))
                textHaloColor(android.graphics.Color.BLACK)
                textHaloWidth(2.0)
                textOffset(listOf(0.0, 2.1))
                textAllowOverlap(true)
                textIgnorePlacement(true)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    viewModel: RideViewModel,
    onNavigateToChat: (String) -> Unit = {}
) {
    val riders         by viewModel.riders.collectAsState()
    val rideInvites    by viewModel.rideInvites.collectAsState()
    val rideInviteLabels by viewModel.rideInviteLabels.collectAsState()
    val currentRideId  by viewModel.currentRideId.collectAsState()
    val waypoints      by viewModel.currentWaypoints.collectAsState()
    val currentLocation by viewModel.currentLocation.collectAsState()
    val followMode     by viewModel.followMode.collectAsState()
    val isDayMode      by viewModel.isDayMode.collectAsState()
    val isOnline       by viewModel.isOnline.collectAsState()
    val destLat        by viewModel.destLat.collectAsState()
    val destLng        by viewModel.destLng.collectAsState()
    val distToDest     by viewModel.distanceToDestinationKm.collectAsState()
    val trackingMode   by viewModel.trackingMode.collectAsState()
    val currentSpeedKmh by viewModel.currentSpeedKmh.collectAsState()
    val rideDurationMillis by viewModel.rideDurationMillis.collectAsState()
    val recentlyReachedWaypoint by viewModel.recentlyReachedWaypoint.collectAsState()
    val rideOwnerUid   by viewModel.rideOwnerUid.collectAsState()
    var showTrackingModeMenu by remember { mutableStateOf(false) }
    val context        = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Route polyline & navigation steps state
    var routePoints by remember { mutableStateOf<List<LatLng>>(emptyList()) }
    var navigationSteps by remember { mutableStateOf<List<NavigationStep>>(emptyList()) }
    var routeDurationSeconds by remember { mutableStateOf(0.0) }
    var routeDistanceMeters by remember { mutableStateOf(0.0) }
    var lastRouteFetchLocation by remember { mutableStateOf<LatLng?>(null) }
    var lastReachedCount by remember { mutableStateOf(0) }

    // Fetch route via fetchRouteData (Mapbox Directions API / OSRM)
    LaunchedEffect(currentRideId, currentLocation, destLat, destLng, waypoints) {
        val loc = currentLocation
        if (!currentRideId.isNullOrBlank() && loc != null && destLat != 0.0 && destLng != 0.0) {
            val reachedCount = waypoints.count { it.isReached }
            val distMoved = lastRouteFetchLocation?.let {
                calculateDistance(it, loc) * 1000f
            } ?: 100f

            if (routePoints.isEmpty() || distMoved > 50f || reachedCount != lastReachedCount) {
                val routeResult = fetchRouteData(loc, destLat, destLng, waypoints)
                routePoints = routeResult.points
                navigationSteps = routeResult.steps
                routeDurationSeconds = routeResult.durationSeconds
                routeDistanceMeters = routeResult.distanceMeters
                lastRouteFetchLocation = loc
                lastReachedCount = reachedCount
            }
        } else {
            routePoints = emptyList()
            navigationSteps = emptyList()
            routeDurationSeconds = 0.0
            routeDistanceMeters = 0.0
            lastRouteFetchLocation = null
            lastReachedCount = 0
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    val mapView = remember {
        MapView(context)
    }

    var isAutoFollowEnabled by remember { mutableStateOf(true) }
    var focusedRiderId by remember { mutableStateOf<String?>(null) }

    val moveListener = remember {
        object : OnMoveListener {
            override fun onMoveBegin(detector: MoveGestureDetector) {
                isAutoFollowEnabled = false
                focusedRiderId = null
            }
            override fun onMove(detector: MoveGestureDetector): Boolean = false
            override fun onMoveEnd(detector: MoveGestureDetector) {}
        }
    }

    val scaleListener = remember {
        object : OnScaleListener {
            override fun onScaleBegin(detector: StandardScaleGestureDetector) {
                isAutoFollowEnabled = false
                focusedRiderId = null
            }
            override fun onScale(detector: StandardScaleGestureDetector) {}
            override fun onScaleEnd(detector: StandardScaleGestureDetector) {}
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        mapView.gestures.addOnMoveListener(moveListener)
        mapView.gestures.addOnScaleListener(scaleListener)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.gestures.removeOnMoveListener(moveListener)
            mapView.gestures.removeOnScaleListener(scaleListener)
            mapView.onDestroy()
        }
    }

    // Load Mapbox style when isDayMode changes (Style.DARK for night theme, Style.LIGHT for day theme)
    LaunchedEffect(isDayMode) {
        val styleUri = if (isDayMode) Style.LIGHT else Style.DARK
        mapView.mapboxMap.loadStyle(styleUri) { style ->
            setupMapStyle(context, style)
            if (currentRideId.isNullOrBlank()) {
                updateMapData(style, emptyList(), 0.0, 0.0, emptyList(), emptyList(), viewModel.riderId, null)
            } else {
                updateMapData(style, routePoints, destLat, destLng, waypoints, riders, viewModel.riderId, rideOwnerUid)
            }
        }
    }

    // Update map data whenever ride state, routePoints, destLat, destLng, waypoints, riders, or leader changes
    LaunchedEffect(currentRideId, routePoints, destLat, destLng, waypoints, riders, rideOwnerUid) {
        mapView.mapboxMap.getStyle { style ->
            if (style != null) {
                if (currentRideId.isNullOrBlank()) {
                    updateMapData(style, emptyList(), 0.0, 0.0, emptyList(), emptyList(), viewModel.riderId, null)
                } else {
                    updateMapData(style, routePoints, destLat, destLng, waypoints, riders, viewModel.riderId, rideOwnerUid)
                }
            }
        }
    }

    val currentRider = riders.firstOrNull { it.id == viewModel.riderId }
    val leaderRider = riders.firstOrNull { it.id == rideOwnerUid } ?: riders.firstOrNull()

    // Handle camera animation with 3D tilted navigation perspective
    LaunchedEffect(currentLocation, riders, followMode, isAutoFollowEnabled, focusedRiderId, currentRideId) {
        val trackedTeammate = if (!currentRideId.isNullOrBlank()) {
            focusedRiderId?.let { id -> riders.firstOrNull { it.id == id } }
        } else null
        if (trackedTeammate != null) {
            mapView.mapboxMap.setCamera(
                CameraOptions.Builder()
                    .center(Point.fromLngLat(trackedTeammate.lng, trackedTeammate.lat))
                    .zoom(16.5)
                    .pitch(52.0)
                    .bearing(trackedTeammate.bearing.toDouble())
                    .build()
            )
            return@LaunchedEffect
        }

        if (!isAutoFollowEnabled) return@LaunchedEffect

        val isRideActive = !currentRideId.isNullOrBlank()
        val targetLoc = when {
            !isRideActive -> currentLocation
            followMode == FollowMode.FOLLOW_ME -> currentLocation
            else -> leaderRider?.let { LatLng(it.lat, it.lng) }
        }
        val targetBearing = when {
            !isRideActive -> 0.0
            followMode == FollowMode.FOLLOW_ME -> currentRider?.bearing?.toDouble() ?: 0.0
            else -> leaderRider?.bearing?.toDouble() ?: 0.0
        }
        if (targetLoc != null) {
            mapView.mapboxMap.setCamera(
                CameraOptions.Builder()
                    .center(Point.fromLngLat(targetLoc.longitude, targetLoc.latitude))
                    .zoom(if (isRideActive) 16.5 else 15.0)
                    .pitch(if (isRideActive) 52.0 else 0.0) // 3D navigation tilt during active ride, flat north-up when idle
                    .bearing(targetBearing) // Heading up during ride
                    .build()
            )
        }
    }

    val onResumeTracking = {
        focusedRiderId = null
        isAutoFollowEnabled = true
        val isRideActive = !currentRideId.isNullOrBlank()
        val targetLoc = when {
            !isRideActive -> currentLocation
            followMode == FollowMode.FOLLOW_ME -> currentLocation
            else -> leaderRider?.let { LatLng(it.lat, it.lng) }
        }
        val targetBearing = when {
            !isRideActive -> 0.0
            followMode == FollowMode.FOLLOW_ME -> currentRider?.bearing?.toDouble() ?: 0.0
            else -> leaderRider?.bearing?.toDouble() ?: 0.0
        }
        if (targetLoc != null) {
            mapView.camera.flyTo(
                CameraOptions.Builder()
                    .center(Point.fromLngLat(targetLoc.longitude, targetLoc.latitude))
                    .zoom(if (isRideActive) 16.5 else 15.0)
                    .pitch(if (isRideActive) 52.0 else 0.0)
                    .bearing(targetBearing)
                    .build(),
                MapAnimationOptions.mapAnimationOptions {
                    duration(1000L)
                }
            )
        }
    }

    val onlineCount      = riders.count { riderStatus(it) != "OFFLINE" }
    val totalCount       = riders.size + rideInvites.size
    var showEndRideDialog by remember { mutableStateOf(false) }
    var showSosConfirmation by remember { mutableStateOf(false) }
    var selectedRider by remember { mutableStateOf<Rider?>(null) }

    // Reset all local map state immediately whenever ride ends
    LaunchedEffect(currentRideId) {
        if (currentRideId.isNullOrBlank()) {
            focusedRiderId = null
            selectedRider = null
            isAutoFollowEnabled = true
            routePoints = emptyList()
            navigationSteps = emptyList()
            routeDurationSeconds = 0.0
            routeDistanceMeters = 0.0
            lastRouteFetchLocation = null
            lastReachedCount = 0
            mapView.mapboxMap.getStyle { style ->
                updateMapData(style, emptyList(), 0.0, 0.0, emptyList(), emptyList(), viewModel.riderId, null)
            }
            currentLocation?.let { loc ->
                mapView.camera.flyTo(
                    CameraOptions.Builder()
                        .center(Point.fromLngLat(loc.longitude, loc.latitude))
                        .zoom(15.0)
                        .pitch(0.0)
                        .bearing(0.0)
                        .build(),
                    MapAnimationOptions.mapAnimationOptions {
                        duration(800L)
                    }
                )
            }
        }
    }

    val scaffoldState = rememberBottomSheetScaffoldState()

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = 100.dp,
        sheetContainerColor = SurfaceColor,
        sheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        sheetContent = {
            RiderStatusPanel(
                modifier = Modifier.fillMaxHeight(0.6f),
                riders = riders,
                invites = rideInvites,
                inviteLabels = rideInviteLabels,
                myLoc = currentLocation,
                myId = viewModel.riderId,
                leaderUid = rideOwnerUid,
                focusedRiderId = focusedRiderId,
                onSelectRider = { rider ->
                    selectedRider = rider
                    if (rider.id == viewModel.riderId) {
                        onResumeTracking()
                    } else {
                        isAutoFollowEnabled = false
                        focusedRiderId = rider.id
                        mapView.camera.flyTo(
                            CameraOptions.Builder()
                                .center(Point.fromLngLat(rider.lng, rider.lat))
                                .zoom(16.5)
                                .pitch(52.0)
                                .bearing(rider.bearing.toDouble())
                                .build(),
                            MapAnimationOptions.mapAnimationOptions {
                                duration(900L)
                            }
                        )
                        Toast.makeText(context, "Tracking ${rider.name.ifBlank { "Rider" }}", Toast.LENGTH_SHORT).show()
                    }
                    coroutineScope.launch {
                        scaffoldState.bottomSheetState.partialExpand()
                    }
                },
                onCall = { rider ->
                    selectedRider = rider
                    launchDialer(context, rider)
                },
                onMessage = { _ -> currentRideId?.let(onNavigateToChat) }
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().background(DarkBackground).padding(paddingValues)) {

        // ── MAP (Mapbox MapView inside AndroidView) ──────────────────────────
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        // ── TOP SECTION (Turn Banner & Ride Info) ─────────────────────────
        val isRideActive = !currentRideId.isNullOrBlank()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .align(Alignment.TopCenter)
        ) {
            // Live Turn-by-Turn Maneuver Banner (Google Maps style)
            val currentStep = if (isRideActive) navigationSteps.firstOrNull() else null
            AnimatedVisibility(
                visible = currentStep != null,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it }
            ) {
                currentStep?.let { step ->
                    NavigationTurnBanner(step = step)
                }
            }

            // Smart Waypoint Reached Celebration Banner
            AnimatedVisibility(
                visible = isRideActive && recentlyReachedWaypoint != null,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it }
            ) {
                recentlyReachedWaypoint?.let { reachedWp ->
                    val nextStop = waypoints.firstOrNull { !it.isReached }
                    WaypointReachedBanner(
                        reachedWaypoint = reachedWp,
                        nextStopName = nextStop?.name,
                        onDismiss = { viewModel.dismissReachedWaypointBanner() }
                    )
                }
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                colors = CardDefaults.cardColors(containerColor = DarkBackground.copy(alpha = 0.86f)),
                shape = RoundedCornerShape(16.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (isRideActive) BrightNeonGreen.copy(alpha = 0.3f) else SurfaceStroke
                )
            ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isRideActive) BrightNeonGreen else Color.Gray)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (isRideActive) "ACTIVE" else "NO ACTIVE RIDE",
                            color = if (isRideActive) BrightNeonGreen else Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp
                        )
                        currentRideId?.let { rideId ->
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "ID: $rideId",
                                color = Color.LightGray,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        val clip = android.content.ClipData.newPlainText("Ride ID", rideId)
                                        clipboard.setPrimaryClip(clip)
                                        Toast.makeText(context, "Ride ID copied to clipboard", Toast.LENGTH_SHORT).show()
                                    }
                                    .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (isRideActive) {
                        val distKm = distToDest
                        Text(
                            if (distKm != null) "%.1f KM".format(distKm) else "-- KM",
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        )
                        Text(
                            "KM REMAINING",
                            color = BrightNeonGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp
                        )
                    } else {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "READY TO RIDE",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Start or join a ride from Home",
                            color = Color.Gray,
                            fontSize = 11.sp
                        )
                    }
                }

                // END RIDE BUTTON (only visible when a ride is active)
                if (isRideActive) {
                    IconButton(
                        onClick = { showEndRideDialog = true },
                        modifier = Modifier
                            .padding(horizontal = 8.dp)
                            .clip(CircleShape)
                            .background(ErrorRed.copy(alpha = 0.12f))
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "End Ride", tint = ErrorRed, modifier = Modifier.size(24.dp))
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    if (isRideActive) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.People, contentDescription = null, tint = BrightNeonGreen, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("$onlineCount/$totalCount Riders", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.toggleDayMode() }, modifier = Modifier.size(24.dp)) {
                            Icon(
                                if (isDayMode) Icons.Default.Nightlight else Icons.Default.LightMode,
                                contentDescription = "Toggle Theme",
                                tint = if (isDayMode) Color.Gray else BrightNeonGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            if (isOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = if (isOnline) NeonBlue else ErrorRed,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(Icons.Default.GpsFixed, contentDescription = null, tint = NeonBlue, modifier = Modifier.size(14.dp))
                    }
                }
            }
            }
        }

        // ── FLOATING ACTION BUTTONS (Right Side) ────────────────────────
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box {
                ActionButton(
                    icon = when (trackingMode) {
                        com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY -> Icons.Default.Speed
                        com.rideconnect.app.models.TrackingMode.BALANCED -> Icons.Default.ElectricBolt
                        com.rideconnect.app.models.TrackingMode.BATTERY_SAVER -> Icons.Default.BatteryFull
                    },
                    color = when (trackingMode) {
                        com.rideconnect.app.models.TrackingMode.HIGH_ACCURACY -> BrightNeonGreen
                        com.rideconnect.app.models.TrackingMode.BALANCED -> NeonBlue
                        com.rideconnect.app.models.TrackingMode.BATTERY_SAVER -> Color.Yellow
                    }
                ) {
                    showTrackingModeMenu = true
                }

                DropdownMenu(
                    expanded = showTrackingModeMenu,
                    onDismissRequest = { showTrackingModeMenu = false },
                    modifier = Modifier.background(SurfaceColor)
                ) {
                    com.rideconnect.app.models.TrackingMode.values().forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(mode.icon, fontSize = 16.sp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = mode.label,
                                        color = if (trackingMode == mode) BrightNeonGreen else Color.White,
                                        fontWeight = if (trackingMode == mode) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            },
                            onClick = {
                                viewModel.setTrackingMode(mode)
                                showTrackingModeMenu = false
                                Toast.makeText(context, "Tracking set to ${mode.label}", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }
            }

            ActionButton(Icons.Default.Chat, BrightNeonGreen) {
                val rideId = currentRideId
                if (rideId != null) {
                    onNavigateToChat(rideId)
                } else {
                    Toast.makeText(context, "Start or join a ride first", Toast.LENGTH_SHORT).show()
                }
            }
            ActionButton(Icons.Default.Call, NeonBlue) {
                val riderToCall = selectedRider?.takeIf { it.id != viewModel.riderId }
                    ?: riders.firstOrNull { it.id != viewModel.riderId }
                when {
                    currentRideId == null -> Toast.makeText(context, "Start or join a ride first", Toast.LENGTH_SHORT).show()
                    riderToCall == null -> Toast.makeText(context, "No other rider to call yet", Toast.LENGTH_SHORT).show()
                    else -> launchDialer(context, riderToCall)
                }
            }
            ActionButton(Icons.Default.Warning, ErrorRed) {
                if (currentRideId == null) {
                    Toast.makeText(context, "Start or join a ride first", Toast.LENGTH_SHORT).show()
                } else {
                    showSosConfirmation = true
                }
            }
        }

        // ── RIDER COCKPIT HUD (Bottom Left: Live Speedometer + ETA + Ride Time) ──
        RiderCockpitHud(
            speedKmh = currentSpeedKmh,
            routeDurationSeconds = routeDurationSeconds,
            routeDistanceMeters = routeDistanceMeters,
            fallbackDistanceKm = distToDest,
            rideDurationMillis = rideDurationMillis,
            isRideActive = currentRideId != null,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, bottom = 18.dp)
        )

        // ── FOCUS RIDER FLOATING BUTTON (Visible when user pans away or inspects a teammate) ──
        AnimatedVisibility(
            visible = !isAutoFollowEnabled || focusedRiderId != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp)
        ) {
            Button(
                onClick = onResumeTracking,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DarkBackground.copy(alpha = 0.94f),
                    contentColor = BrightNeonGreen
                ),
                shape = RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, BrightNeonGreen),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Navigation,
                    contentDescription = "Focus Rider",
                    tint = BrightNeonGreen,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (focusedRiderId != null) "BACK TO ME" else "FOCUS RIDER",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.sp
                )
            }
        }

        // ── DIALOGS ───────────────────────────────────────────────────────
        if (showSosConfirmation) {
            AlertDialog(
                onDismissRequest = { showSosConfirmation = false },
                title = { Text("EMERGENCY SOS", color = ErrorRed, fontWeight = FontWeight.Black) },
                text = { Text("This will send your live location and an emergency alert to all riders in the group. Proceed?") },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.triggerSos()
                            showSosConfirmation = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                    ) {
                        Text("SEND SOS", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSosConfirmation = false }) {
                        Text("CANCEL", color = Color.Gray)
                    }
                },
                containerColor = SurfaceColor,
                titleContentColor = Color.White,
                textContentColor = Color.LightGray
            )
        }

        if (showEndRideDialog) {
            AlertDialog(
                onDismissRequest = { showEndRideDialog = false },
                title = { Text("END RIDE?", color = Color.White, fontWeight = FontWeight.Black) },
                text = { Text("Are you sure you want to end this ride? Your trip will be saved and tracking will stop.", color = Color.LightGray) },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.endRide()
                            showEndRideDialog = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                    ) {
                        Text("END MISSION", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEndRideDialog = false }) {
                        Text("CANCEL", color = Color.Gray)
                    }
                },
                containerColor = SurfaceColor
            )
        }
        }
    }
}

@Composable
fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, onClick: () -> Unit) {
    FloatingActionButton(
        onClick = onClick,
        containerColor = color,
        contentColor = Color.Black,
        shape = CircleShape,
        modifier = Modifier.size(56.dp)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

@Composable
fun FollowModeTab(text: String, isSelected: Boolean, onClick: () -> Unit) {
    val bgColor by animateColorAsState(if (isSelected) BrightNeonGreen else Color.Transparent)
    val textColor by animateColorAsState(if (isSelected) Color.Black else Color.Gray)

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(text, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RiderStatusPanel(
    modifier: Modifier,
    riders: List<Rider>,
    invites: List<String>,
    inviteLabels: Map<String, String>,
    myLoc: LatLng?,
    myId: String,
    leaderUid: String?,
    focusedRiderId: String?,
    onSelectRider: (Rider) -> Unit,
    onCall: (Rider) -> Unit,
    onMessage: (Rider) -> Unit
) {
    Column(modifier = modifier.padding(horizontal = 24.dp).padding(top = 8.dp)) {
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SurfaceStroke)
                .align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("RIDER STATUS", color = BrightNeonGreen, fontSize = 12.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("Tap rider to locate", color = Color.Gray, fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.height(16.dp))

        if (riders.isEmpty()) {
            Text(
                text = "No active ride — start or join a ride to see squad members",
                color = Color.Gray,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(riders) { rider ->
                    RiderRow(
                        rider = rider,
                        myLoc = myLoc,
                        isMe = rider.id == myId,
                        isLeader = !leaderUid.isNullOrBlank() && rider.id == leaderUid,
                        isFocused = rider.id == focusedRiderId,
                        onClick = { onSelectRider(rider) },
                        onCall = onCall,
                        onMessage = onMessage
                    )
                }
            }
        }
    }
}

@Composable
fun RiderRow(
    rider: Rider,
    myLoc: LatLng?,
    isMe: Boolean,
    isLeader: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    onCall: (Rider) -> Unit,
    onMessage: (Rider) -> Unit
) {
    val status = riderStatus(rider)
    val distance = calculateDistance(myLoc, LatLng(rider.lat, rider.lng))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                when {
                    isFocused -> BrightNeonGreen.copy(alpha = 0.14f)
                    isMe -> SurfaceContainer
                    else -> SurfaceColor
                }
            )
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background((if (isMe) NeonBlue else statusColor(status)).copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(initials(rider.name), color = if (isMe) NeonBlue else statusColor(status), fontWeight = FontWeight.Black)
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isMe) "YOU (${rider.name})" else rider.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                if (isLeader) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "👑 LEAD",
                        color = WarningAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .background(WarningAmber.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(statusColor(status)))
                Spacer(modifier = Modifier.width(6.dp))
                Text(status, color = statusColor(status), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(12.dp))
                Text("${rider.speedKmh.toInt()} km/h", color = Color.Gray, fontSize = 11.sp)
                if (!isMe) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("•", color = Color.DarkGray, fontSize = 11.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("%.1f km away".format(distance), color = Color.Gray, fontSize = 11.sp)
                }
            }
        }
        if (!isMe) {
            Row {
                IconButton(onClick = { onCall(rider) }) { Icon(Icons.Default.Call, contentDescription = null, tint = NeonBlue) }
                IconButton(onClick = { onMessage(rider) }) { Icon(Icons.Default.Chat, contentDescription = null, tint = BrightNeonGreen) }
            }
        }
    }
}

/** Google Maps style next-turn navigation banner */
@Composable
private fun NavigationTurnBanner(
    step: NavigationStep,
    modifier: Modifier = Modifier
) {
    val maneuverIcon = when {
        step.maneuverModifier.contains("slight left", true) -> Icons.Default.TurnSlightLeft
        step.maneuverModifier.contains("slight right", true) -> Icons.Default.TurnSlightRight
        step.maneuverModifier.contains("sharp left", true) -> Icons.Default.TurnSharpLeft
        step.maneuverModifier.contains("sharp right", true) -> Icons.Default.TurnSharpRight
        step.maneuverModifier.contains("left", true) -> Icons.Default.TurnLeft
        step.maneuverModifier.contains("right", true) -> Icons.Default.TurnRight
        step.maneuverModifier.contains("uturn", true) -> Icons.Default.RotateLeft
        step.maneuverType.contains("roundabout", true) -> Icons.Default.Refresh
        step.maneuverType.contains("arrive", true) -> Icons.Default.Flag
        else -> Icons.Default.Straight
    }

    val distDisplay = when {
        step.distanceMeters >= 1000 -> "%.1f km".format(step.distanceMeters / 1000)
        step.distanceMeters > 0 -> "${(step.distanceMeters / 10).toInt() * 10} m"
        else -> "NOW"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F1E16)), // Deep high-contrast cockpit green-black
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, BrightNeonGreen.copy(alpha = 0.8f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Maneuver Icon badge
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(BrightNeonGreen.copy(alpha = 0.2f))
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = maneuverIcon,
                    contentDescription = null,
                    tint = BrightNeonGreen,
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Distance & Next Action Text
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = distDisplay,
                    color = BrightNeonGreen,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    letterSpacing = (-0.5).sp
                )
                Text(
                    text = step.instruction.ifBlank { "Continue on current road" },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Handlebar Cockpit HUD showing Live Speedometer, ETA & Trip Stats */
@Composable
private fun RiderCockpitHud(
    speedKmh: Float,
    routeDurationSeconds: Double,
    routeDistanceMeters: Double,
    fallbackDistanceKm: Float?,
    rideDurationMillis: Long,
    isRideActive: Boolean,
    modifier: Modifier = Modifier
) {
    val speedInt = speedKmh.toInt().coerceAtLeast(0)
    val speedColor = when {
        speedInt >= 110 -> ErrorRed
        speedInt >= 80 -> WarningAmber
        else -> BrightNeonGreen
    }

    val etaText = remember(routeDurationSeconds) {
        if (routeDurationSeconds > 0) {
            val totalMins = (routeDurationSeconds / 60).toInt().coerceAtLeast(1)
            val hrs = totalMins / 60
            val mins = totalMins % 60
            if (hrs > 0) "${hrs}h ${mins}m" else "$mins min"
        } else {
            "-- min"
        }
    }

    val arrivalClockText = remember(routeDurationSeconds) {
        if (routeDurationSeconds > 0) {
            val arrivalMillis = System.currentTimeMillis() + (routeDurationSeconds * 1000).toLong()
            val fmt = java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault())
            fmt.format(java.util.Date(arrivalMillis))
        } else {
            null
        }
    }

    val distanceText = when {
        routeDistanceMeters > 0 -> "%.1f km".format(routeDistanceMeters / 1000.0)
        fallbackDistanceKm != null -> "%.1f km".format(fallbackDistanceKm)
        else -> "-- km"
    }

    val elapsedText = remember(rideDurationMillis) {
        val totalSecs = (rideDurationMillis / 1000).coerceAtLeast(0)
        val hrs = totalSecs / 3600
        val mins = (totalSecs % 3600) / 60
        val secs = totalSecs % 60
        if (hrs > 0) String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", hrs, mins, secs)
        else String.format(java.util.Locale.getDefault(), "%02d:%02d", mins, secs)
    }

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = DarkBackground.copy(alpha = 0.92f)),
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.2.dp, speedColor.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Speedometer Gauge Circle
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(speedColor.copy(alpha = 0.14f))
                    .drawBehind {
                        drawCircle(
                            color = speedColor,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$speedInt",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        lineHeight = 20.sp
                    )
                    Text(
                        text = "KM/H",
                        color = speedColor,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            if (isRideActive || routeDurationSeconds > 0) {
                Spacer(modifier = Modifier.width(12.dp))

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // ETA & Arrival Clock
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = etaText,
                            color = BrightNeonGreen,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        )
                        if (arrivalClockText != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "($arrivalClockText)",
                                color = Color.LightGray,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Route Distance & Elapsed Time
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = distanceText,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isRideActive) {
                            Text(
                                text = "  •  ",
                                color = Color.Gray,
                                fontSize = 12.sp
                            )
                            Text(
                                text = elapsedText,
                                color = NeonBlue,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Animated notification banner when a waypoint / stop is automatically reached */
@Composable
private fun WaypointReachedBanner(
    reachedWaypoint: com.rideconnect.app.models.Waypoint,
    nextStopName: String?,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A2E1B)),
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, BrightNeonGreen),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(BrightNeonGreen),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Reached",
                    tint = Color.Black,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "STOP REACHED: ${reachedWaypoint.name.ifBlank { "Waypoint" }}",
                    color = BrightNeonGreen,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = if (nextStopName != null) "Next stop: $nextStopName" else "Routing to final destination",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color.LightGray, modifier = Modifier.size(16.dp))
            }
        }
    }
}

