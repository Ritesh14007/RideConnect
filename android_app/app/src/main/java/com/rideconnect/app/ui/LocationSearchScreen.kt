package com.rideconnect.app.ui

import com.rideconnect.app.ui.theme.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder

private data class PhotonResult(
    val name: String,
    val secondaryText: String,
    val latitude: Double,
    val longitude: Double
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationSearchScreen(
    onLocationSelected: (String, Double, Double) -> Unit,
    onBack: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var predictions by remember { mutableStateOf<List<PhotonResult>>(emptyList()) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        if (query.length > 2) {
            delay(350)
            predictions = withContext(Dispatchers.IO) {
                try {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    val json = JSONObject(URL("https://photon.komoot.io/api/?q=$encoded&limit=8").readText())
                    val features = json.optJSONArray("features") ?: JSONArray()
                    buildList {
                        for (i in 0 until features.length()) {
                            val feature = features.getJSONObject(i)
                            val properties = feature.optJSONObject("properties") ?: JSONObject()
                            val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
                            val name = properties.optString("name").ifBlank { properties.optString("street") }
                            val city = properties.optString("city")
                            val country = properties.optString("country")
                            val secondary = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
                            if (name.isNotBlank()) {
                                add(
                                    PhotonResult(
                                        name = name,
                                        secondaryText = secondary,
                                        latitude = coordinates.getDouble(1),
                                        longitude = coordinates.getDouble(0)
                                    )
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    errorMessage = "Location search failed"
                    emptyList()
                }
            }
            errorMessage = null
        } else {
            predictions = emptyList()
            errorMessage = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.ArrowBack,
                contentDescription = "Back",
                tint = BrightNeonGreen,
                modifier = Modifier.clickable { onBack() }
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                "SELECT LOCATION",
                color = BrightNeonGreen,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // SEARCH INPUT
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            placeholder = { Text("Search location...", color = Color.Gray) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = BrightNeonGreen) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, null, tint = Color.Gray)
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SurfaceContainerHigh,
                unfocusedContainerColor = SurfaceContainerHigh,
                focusedIndicatorColor = BrightNeonGreen,
                unfocusedIndicatorColor = Color.DarkGray,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp)
        )

        errorMessage?.let { msg ->
            Text(
                text = msg,
                color = ErrorRed,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 16.dp, start = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn {
            items(predictions) { prediction ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val label = listOf(prediction.name, prediction.secondaryText)
                                .filter { it.isNotBlank() }
                                .joinToString(", ")
                            onLocationSelected(label, prediction.latitude, prediction.longitude)
                        }
                        .padding(vertical = 12.dp, horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.LocationOn, null, tint = Color.Gray, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(
                            prediction.name,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            prediction.secondaryText,
                            color = Color.Gray,
                            fontSize = 12.sp
                        )
                    }
                }
                Divider(color = Color.DarkGray, thickness = 0.5.dp)
            }
        }
    }
}
