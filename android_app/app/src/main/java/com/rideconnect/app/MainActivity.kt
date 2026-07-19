package com.rideconnect.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.rideconnect.app.ui.theme.RideConnectTheme

class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Handle Permission granted/rejected */ }

    private lateinit var viewModel: com.rideconnect.app.viewmodel.RideViewModel
    private lateinit var authViewModel: com.rideconnect.app.viewmodel.AuthViewModel

    // Holds the oobCode extracted from a password-reset deep link
    private var pendingOobCode: String? = null
    // Holds the ride code extracted from a join invite deep link
    private var pendingJoinCode: String? = null
    private var navController: NavController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        viewModel = androidx.lifecycle.ViewModelProvider(this)[com.rideconnect.app.viewmodel.RideViewModel::class.java]
        authViewModel = androidx.lifecycle.ViewModelProvider(this)[com.rideconnect.app.viewmodel.AuthViewModel::class.java]

        checkPermissions()

        // Initialize Google Places
        if (!com.google.android.libraries.places.api.Places.isInitialized()) {
            val apiKey = getString(R.string.google_maps_key)
            com.google.android.libraries.places.api.Places.initialize(applicationContext, apiKey)
        }

        // Handle deep link that started the activity
        handleDeepLink(intent)

        setContent {
            RideConnectTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RideConnectApp(
                        viewModel = viewModel,
                        authViewModel = authViewModel,
                        initialOobCode = pendingOobCode,
                        initialJoinCode = pendingJoinCode,
                        onNavControllerReady = { navController = it }
                    )
                }
            }
        }
    }

    // Called when a deep link arrives while the app is already running (singleTask)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val uri = intent.data ?: return
        // Check for join invite link first (works for both schemes)
        val joinCode = extractJoinCode(uri)
        if (joinCode != null) {
            navController?.navigate("main") {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
            // Small delay to let navigation settle, then navigate to join tab
            android.os.Handler(mainLooper).postDelayed({
                navController?.navigate("main_join/$joinCode") {
                    launchSingleTop = true
                }
            }, 300)
            return
        }
        when {
            // HTTPS deep link with oobCode (App Links - needs assetlinks.json)
            uri.scheme == "https" -> {
                val oobCode = extractOobCode(uri)
                if (oobCode != null) {
                    navController?.navigate("reset_password/$oobCode") {
                        launchSingleTop = true
                    }
                }
            }
            // Custom scheme: user tapped "Back to RideConnect" after web password reset
            uri.scheme == "rideconnect" -> {
                navController?.navigate("login") {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }

    private fun handleDeepLink(intent: Intent?) {
        val uri = intent?.data ?: return
        // Check for join invite link first
        val joinCode = extractJoinCode(uri)
        if (joinCode != null) {
            pendingJoinCode = joinCode
            return
        }
        when {
            uri.scheme == "https" -> {
                val oobCode = extractOobCode(uri)
                if (oobCode != null) pendingOobCode = oobCode
            }
            uri.scheme == "rideconnect" -> {
                // Arrived via continueUrl after web reset — just show login
                // pendingOobCode stays null → startDestination = login
            }
        }
    }

    private fun extractOobCode(uri: Uri?): String? {
        if (uri == null) return null
        val mode = uri.getQueryParameter("mode")
        val code = uri.getQueryParameter("oobCode")
        return if (mode == "resetPassword" && !code.isNullOrBlank()) code else null
    }

    /** Extract ride join code from rideconnect://join?code=XXX or https://rideconnect.app/join?code=XXX */
    private fun extractJoinCode(uri: Uri?): String? {
        if (uri == null) return null
        val code = uri.getQueryParameter("code")
        if (!code.isNullOrBlank()) {
            // Verify it's a join path: rideconnect://join or https://rideconnect.app/join
            val isCustomSchemeJoin = uri.scheme == "rideconnect" && uri.host == "join"
            val isHttpJoin = (uri.scheme == "https" || uri.scheme == "http") && uri.path?.startsWith("/join") == true
            if (isCustomSchemeJoin || isHttpJoin) return code.trim().uppercase()
        }
        return null
    }

    private fun checkPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(arrayOf(permission))
            }
        }
    }
}

@Composable
fun RideConnectApp(
    viewModel: com.rideconnect.app.viewmodel.RideViewModel,
    authViewModel: com.rideconnect.app.viewmodel.AuthViewModel,
    initialOobCode: String? = null,
    initialJoinCode: String? = null,
    onNavControllerReady: (NavController) -> Unit = {}
) {
    val rootNavController = rememberNavController()

    LaunchedEffect(rootNavController) {
        onNavControllerReady(rootNavController)
    }

    val currentUser = FirebaseAuth.getInstance().currentUser
    LaunchedEffect(currentUser) {
        currentUser?.uid?.let { uid ->
            FirebaseCrashlytics.getInstance().setUserId(uid)
        }
    }

    val startDestination = when {
        initialOobCode != null -> "reset_password/$initialOobCode"
        FirebaseAuth.getInstance().currentUser != null -> "main"
        else -> "login"
    }

    NavHost(navController = rootNavController, startDestination = startDestination) {
        composable("login") {
            com.rideconnect.app.ui.LoginScreen(
                authViewModel = authViewModel,
                onNavigateToHome = {
                    rootNavController.navigate("main") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("main") {
            com.rideconnect.app.ui.MainScreen(
                rideViewModel = viewModel,
                authViewModel = authViewModel,
                rootNavController = rootNavController,
                initialJoinCode = initialJoinCode
            )
        }
        composable("reset_password/{oobCode}") { backStackEntry ->
            val oobCode = backStackEntry.arguments?.getString("oobCode") ?: ""
            com.rideconnect.app.ui.ResetPasswordScreen(
                oobCode = oobCode,
                authViewModel = authViewModel,
                onPasswordReset = {
                    rootNavController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    }
}
