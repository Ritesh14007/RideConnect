package com.rideconnect.app.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rideconnect.app.R
import com.rideconnect.app.ui.theme.*
import com.rideconnect.app.viewmodel.AuthState
import com.rideconnect.app.viewmodel.AuthViewModel

@Composable
fun LoginScreen(
    authViewModel: AuthViewModel,
    onNavigateToHome: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var isLoginMode by remember { mutableStateOf(true) }
    var isAwaitingEmailVerification by remember { mutableStateOf(false) }
    var verificationEmail by remember { mutableStateOf("") }

    val context = LocalContext.current
    val authState by authViewModel.authState.collectAsState()
    val isLoading = authState is AuthState.Loading

    LaunchedEffect(authState) {
        when (val state = authState) {
            is AuthState.Success -> {
                onNavigateToHome()
                authViewModel.resetState()
            }
            is AuthState.EmailVerificationSent -> {
                verificationEmail = state.email.ifBlank { email.trim() }
                isAwaitingEmailVerification = true
                Toast.makeText(context, "Verification email sent", Toast.LENGTH_SHORT).show()
            }
            is AuthState.EmailVerificationRequired -> {
                verificationEmail = state.email.ifBlank { email.trim() }
                isAwaitingEmailVerification = true
                Toast.makeText(context, "Verify your email before logging in", Toast.LENGTH_SHORT).show()
            }
            is AuthState.PasswordResetEmailSent -> {
                Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
                authViewModel.resetState()
            }
            else -> Unit
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(40.dp))

            Image(
                painter = painterResource(id = R.drawable.rideconnect_logo_nobg),
                contentDescription = "RideConnect logo",
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .height(118.dp),
                contentScale = ContentScale.Fit
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "RIDE",
                    color = Color.White,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "CONNECT",
                    color = BrightNeonGreen,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontStyle = FontStyle.Italic
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(SurfaceColor)
                    .padding(24.dp)
            ) {
                if (isAwaitingEmailVerification) {
                    EmailVerificationPanel(
                        email = verificationEmail.ifBlank { email.trim() },
                        authState = authState,
                        onCheckVerification = { authViewModel.checkEmailVerification() },
                        onResendVerification = { authViewModel.resendEmailVerification() },
                        onBackToLogin = {
                            isAwaitingEmailVerification = false
                            isLoginMode = true
                            authViewModel.signOut()
                            authViewModel.resetState()
                        }
                    )
                } else {
                    AuthForm(
                        isLoginMode = isLoginMode,
                        isLoading = isLoading,
                        authState = authState,
                        fullName = fullName,
                        phoneNumber = phoneNumber,
                        email = email,
                        password = password,
                        confirmPassword = confirmPassword,
                        onFullNameChange = { fullName = it },
                        onPhoneNumberChange = { phoneNumber = it },
                        onEmailChange = { email = it },
                        onPasswordChange = { password = it },
                        onConfirmPasswordChange = { confirmPassword = it },
                        onForgotPassword = { authViewModel.sendPasswordReset(email) },
                        onSubmit = {
                            if (isLoginMode) {
                                authViewModel.login(email, password)
                            } else {
                                authViewModel.register(
                                    fullName = fullName,
                                    phoneNumber = phoneNumber,
                                    email = email,
                                    pass = password,
                                    confirmPass = confirmPassword
                                )
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (isLoginMode) "New to platform? " else "Already riding? ",
                    color = Color.Gray,
                    fontSize = 14.sp
                )
                Text(
                    text = if (isLoginMode) "SIGN UP" else "LOGIN INSTEAD",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        isLoginMode = !isLoginMode
                        isAwaitingEmailVerification = false
                        authViewModel.resetState()
                    }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun AuthForm(
    isLoginMode: Boolean,
    isLoading: Boolean,
    authState: AuthState,
    fullName: String,
    phoneNumber: String,
    email: String,
    password: String,
    confirmPassword: String,
    onFullNameChange: (String) -> Unit,
    onPhoneNumberChange: (String) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onForgotPassword: () -> Unit,
    onSubmit: () -> Unit
) {
    Column {
        Text(
            text = if (isLoginMode) "LOGIN ACCESS" else "CREATE RIDER ACCOUNT",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isLoginMode) {
                "Use your verified RideConnect email."
            } else {
                "A confirmation email will be sent after sign up."
            },
            color = TextOnSurfaceVariant,
            fontSize = 12.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (!isLoginMode) {
            AuthTextField(
                label = "NAME",
                value = fullName,
                placeholder = "FULL NAME",
                onValueChange = onFullNameChange
            )

            Spacer(modifier = Modifier.height(18.dp))

            AuthTextField(
                label = "NUMBER",
                value = phoneNumber,
                placeholder = "PHONE NUMBER",
                keyboardType = KeyboardType.Phone,
                onValueChange = onPhoneNumberChange
            )

            Spacer(modifier = Modifier.height(18.dp))
        }

        AuthTextField(
            label = "EMAIL",
            value = email,
            placeholder = "EMAIL ADDRESS",
            keyboardType = KeyboardType.Email,
            onValueChange = onEmailChange
        )

        Spacer(modifier = Modifier.height(18.dp))

        AuthPasswordField(
            label = "PASSWORD",
            value = password,
            placeholder = if (isLoginMode) "PASSWORD" else "ENTER PASSWORD",
            onValueChange = onPasswordChange
        )

        if (!isLoginMode) {
            Spacer(modifier = Modifier.height(18.dp))
            AuthPasswordField(
                label = "CONFIRM PASSWORD",
                value = confirmPassword,
                placeholder = "CONFIRM PASSWORD",
                onValueChange = onConfirmPasswordChange
            )
        }

        if (isLoginMode) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "FORGOT PASSWORD?",
                color = BrightNeonGreen,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.End)
                    .clickable { onForgotPassword() }
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onSubmit,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrightNeonGreen),
            shape = RoundedCornerShape(16.dp),
            enabled = !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = Color.Black,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    if (isLoginMode) "INITIATE LOGIN" else "CREATE ACCOUNT",
                    color = Color.Black,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.ElectricBolt,
                    contentDescription = null,
                    tint = Color.Black
                )
            }
        }

        if (authState is AuthState.Error) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = authState.message,
                color = ErrorRed,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        InfoRow(
            text = if (isLoginMode) {
                "Email verification is required before app access."
            } else {
                "Name, number, email, and password are saved to your rider profile."
            }
        )
    }
}

@Composable
private fun EmailVerificationPanel(
    email: String,
    authState: AuthState,
    onCheckVerification: () -> Unit,
    onResendVerification: () -> Unit,
    onBackToLogin: () -> Unit
) {
    val isLoading = authState is AuthState.Loading

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(BrightNeonGreen.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Email,
                contentDescription = null,
                tint = BrightNeonGreen,
                modifier = Modifier.size(34.dp)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "EMAIL CONFIRMATION",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "We sent a verification email to${if (email.isBlank()) "." else "\n$email"}",
            color = TextOnSurfaceVariant,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Confirm it from your inbox, then return here.",
            color = Color.Gray,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )

        if (authState is AuthState.Error) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = authState.message,
                color = ErrorRed,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onCheckVerification,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrightNeonGreen),
            shape = RoundedCornerShape(16.dp),
            enabled = !isLoading
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    color = Color.Black,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    "I VERIFIED EMAIL",
                    color = Color.Black,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onResendVerification,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            border = BorderStroke(1.dp, BrightNeonGreen.copy(alpha = 0.6f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = BrightNeonGreen),
            shape = RoundedCornerShape(14.dp),
            enabled = !isLoading
        ) {
            Text("RESEND EMAIL", fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = "BACK TO LOGIN",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { onBackToLogin() }
        )
    }
}

@Composable
private fun AuthTextField(
    label: String,
    value: String,
    placeholder: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    onValueChange: (String) -> Unit
) {
    Text(
        text = label,
        color = Color.Gray,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = Color.DarkGray) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SurfaceContainerHigh,
            unfocusedContainerColor = SurfaceContainerHigh,
            focusedIndicatorColor = BrightNeonGreen,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = BrightNeonGreen
        ),
        shape = RoundedCornerShape(8.dp),
        singleLine = true
    )
}

@Composable
private fun AuthPasswordField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    var showPassword by remember { mutableStateOf(false) }

    Text(
        text = label,
        color = Color.Gray,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, color = Color.DarkGray) },
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(
                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = null,
                    tint = Color.Gray
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = SurfaceContainerHigh,
            unfocusedContainerColor = SurfaceContainerHigh,
            focusedIndicatorColor = BrightNeonGreen,
            unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = BrightNeonGreen
        ),
        shape = RoundedCornerShape(8.dp),
        singleLine = true
    )
}

@Composable
private fun InfoRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = BrightNeonGreen,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            color = Color.Gray,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )
    }
}
