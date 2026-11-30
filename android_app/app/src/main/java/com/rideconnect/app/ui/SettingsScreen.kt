package com.rideconnect.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.rideconnect.app.BuildConfig
import com.rideconnect.app.ui.theme.*
import com.rideconnect.app.viewmodel.AuthState
import com.rideconnect.app.viewmodel.AuthViewModel
import com.rideconnect.app.viewmodel.ProfileViewModel

@Composable
fun SettingsScreen(
    authViewModel: AuthViewModel,
    profileViewModel: ProfileViewModel,
    onLogout: () -> Unit,
    onBack: () -> Unit,
    onNavigateToProfileInfo: () -> Unit,
    onNavigateToHistory: () -> Unit = {},
    onClearLocalHistory: () -> Unit = {},
    onMapThemeChanged: (Boolean) -> Unit = {}
) {
    val profile by profileViewModel.userProfile.collectAsState()
    val authState by authViewModel.authState.collectAsState()
    val displayName = profile?.displayName?.ifBlank { "Rider" } ?: "Rider"
    val category = profile?.category ?: "AMATEUR"
    val email = profile?.email?.ifBlank { "No email linked" } ?: "No email linked"
    val isMetric = profile?.isMetric ?: true
    val isDarkMap = profile?.mapStyleDarkMode != false
    val sharingLocation = profile?.sharingLocation ?: true
    val profilePictureUrl = profile?.profilePictureUrl.orEmpty()

    var showDeleteHistoryDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(authState) {
        when (val state = authState) {
            is AuthState.PasswordResetEmailSent -> {
                Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                authViewModel.resetState()
            }
            is AuthState.Error -> {
                Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
                authViewModel.resetState()
            }
            else -> Unit
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(top = 16.dp)
    ) {
        // TOP APP BAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = BrightNeonGreen)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Settings", color = BrightNeonGreen, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // CLEAN PROFILE SUMMARY CARD
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceContainerHigh)
                    .border(1.dp, SurfaceStroke, RoundedCornerShape(16.dp))
                    .clickable { onNavigateToProfileInfo() }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(SurfaceRaised),
                    contentAlignment = Alignment.Center
                ) {
                    if (profilePictureUrl.isNotBlank()) {
                        AsyncImage(
                            model = profilePictureUrl,
                            contentDescription = "Profile Picture",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Default.DirectionsBike,
                            contentDescription = null,
                            tint = BrightNeonGreen,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(displayName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(email, color = Color.Gray, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$category RIDER",
                        color = BrightNeonGreen,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
                Icon(Icons.Default.ChevronRight, contentDescription = "Edit Profile", tint = Color.Gray)
            }

            Spacer(modifier = Modifier.height(28.dp))
            SettingsSectionHeading("ACCOUNT")
            SettingsListItem(
                icon = Icons.Default.Person,
                title = "Profile Info",
                onClick = onNavigateToProfileInfo,
                trailing = { Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.Gray) }
            )
            SettingsListItem(
                icon = Icons.Default.Lock,
                title = "Reset Password",
                onClick = {
                    if (email != "No email linked") {
                        authViewModel.sendPasswordReset(email)
                    } else {
                        Toast.makeText(context, "No email linked to this account", Toast.LENGTH_SHORT).show()
                    }
                },
                trailing = { Text("Send email", color = Color.Gray, fontSize = 12.sp) }
            )

            Spacer(modifier = Modifier.height(24.dp))
            SettingsSectionHeading("PREFERENCES")
            SettingsListItem(
                icon = Icons.Default.SquareFoot,
                title = "Distance Units",
                trailing = {
                    Row(modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(SurfaceRaised)) {
                        Box(
                            modifier = Modifier
                                .background(if (isMetric) BrightNeonGreen else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { profileViewModel.toggleUnits(true) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("METRIC", color = if (isMetric) Color.Black else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .background(if (!isMetric) BrightNeonGreen else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable { profileViewModel.toggleUnits(false) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("IMP", color = if (!isMetric) Color.Black else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )
            SettingsListItem(
                icon = Icons.Default.Map,
                title = "Map Theme",
                trailing = {
                    Row(modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(SurfaceRaised)) {
                        Box(
                            modifier = Modifier
                                .background(if (!isDarkMap) BrightNeonGreen else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable {
                                    profileViewModel.toggleMapStyle(false)
                                    onMapThemeChanged(false)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("LIGHT", color = if (!isDarkMap) Color.Black else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .background(if (isDarkMap) BrightNeonGreen else Color.Transparent, RoundedCornerShape(8.dp))
                                .clickable {
                                    profileViewModel.toggleMapStyle(true)
                                    onMapThemeChanged(true)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("DARK", color = if (isDarkMap) Color.Black else Color.Gray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            )

            Spacer(modifier = Modifier.height(24.dp))
            SettingsSectionHeading("PRIVACY & DATA")
            SettingsListItem(
                icon = Icons.Default.LocationOn,
                title = "Live Location Sharing",
                trailing = {
                    Switch(
                        checked = sharingLocation,
                        onCheckedChange = { profileViewModel.toggleSharingLocation(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = BrightNeonGreen,
                            uncheckedThumbColor = Color.LightGray
                        )
                    )
                }
            )
            SettingsListItem(
                icon = Icons.Default.History,
                title = "Ride History",
                onClick = onNavigateToHistory,
                trailing = { Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.Gray) }
            )
            SettingsListItem(
                icon = Icons.Default.Delete,
                title = "Clear Ride History",
                onClick = { showDeleteHistoryDialog = true },
                trailing = {
                    Text("DELETE", color = ErrorRed, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                }
            )

            if (showDeleteHistoryDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteHistoryDialog = false },
                    title = { Text("Delete History?", color = Color.White, fontWeight = FontWeight.Bold) },
                    text = { Text("Are you sure you want to permanently delete all your ride records? This cannot be undone.", color = Color.LightGray) },
                    confirmButton = {
                        Button(
                            onClick = {
                                profileViewModel.deleteRideHistory()
                                onClearLocalHistory()
                                showDeleteHistoryDialog = false
                                Toast.makeText(context, "Ride history cleared", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                        ) {
                            Text("DELETE ALL", color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteHistoryDialog = false }) {
                            Text("CANCEL", color = Color.Gray)
                        }
                    },
                    containerColor = SurfaceColor
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // LOG OUT
            Button(
                onClick = {
                    authViewModel.signOut()
                    onLogout()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SurfaceContainerHigh),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("LOG OUT", color = ErrorRed, fontSize = 14.sp, fontWeight = FontWeight.Black)
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                "VERSION ${BuildConfig.VERSION_NAME}",
                color = Color.DarkGray,
                fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(48.dp))
        }
    }
}

@Composable
fun SettingsSectionHeading(title: String) {
    Text(
        text = title,
        color = Color.LightGray,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}

@Composable
fun SettingsListItem(
    icon: ImageVector,
    title: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.Gray, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}
