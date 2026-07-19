package com.rideconnect.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.rideconnect.app.models.UserProfile
import com.rideconnect.app.repository.FirebaseRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthViewModel : ViewModel() {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val repository = FirebaseRepository()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState = _authState.asStateFlow()

    fun login(email: String, pass: String) {
        if (email.isBlank() || pass.isBlank()) {
            _authState.value = AuthState.Error("Email and Password cannot be empty")
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                auth.signInWithEmailAndPassword(email.trim(), pass).await()
                _authState.value = AuthState.Success
            } catch (e: Exception) {
                // If account doesn't exist or wrong password, try registering if we want seamless flow, 
                // but the UI has "Join RideConnect" at the bottom, so let's just fail and let them join.
                _authState.value = AuthState.Error(e.localizedMessage ?: "Authentication failed")
            }
        }
    }

    fun register(
        fullName: String,
        phoneNumber: String,
        email: String,
        pass: String,
        confirmPass: String
    ) {
        val trimmedName = fullName.trim()
        val trimmedPhone = phoneNumber.trim()
        val normalizedEmail = email.trim().lowercase()

        when {
            trimmedName.isBlank() -> {
                _authState.value = AuthState.Error("Name cannot be empty")
                return
            }
            trimmedPhone.isBlank() -> {
                _authState.value = AuthState.Error("Phone number cannot be empty")
                return
            }
            normalizedEmail.isBlank() || pass.isBlank() -> {
                _authState.value = AuthState.Error("Email and Password cannot be empty")
                return
            }
            pass.length < 6 -> {
                _authState.value = AuthState.Error("Password must be at least 6 characters")
                return
            }
            pass != confirmPass -> {
                _authState.value = AuthState.Error("Passwords do not match")
                return
            }
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                val result = auth.createUserWithEmailAndPassword(normalizedEmail, pass).await()
                val user = result.user ?: throw IllegalStateException("Registration failed")
                val profileUpdates = UserProfileChangeRequest.Builder()
                    .setDisplayName(trimmedName)
                    .build()
                user.updateProfile(profileUpdates).await()
                repository.updateUserProfile(
                    UserProfile(
                        uid = user.uid,
                        email = normalizedEmail,
                        displayName = trimmedName,
                        phoneNumber = trimmedPhone
                    )
                )
                _authState.value = AuthState.Success
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Registration failed")
            }
        }
    }

    fun checkEmailVerification() {
        val user = auth.currentUser
        if (user == null) {
            _authState.value = AuthState.Error("Please log in after verifying your email")
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                user.reload().await()
                if (auth.currentUser?.isEmailVerified == true) {
                    _authState.value = AuthState.Success
                } else {
                    _authState.value = AuthState.Error("Email is not verified yet. Check your inbox and try again.")
                }
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Unable to confirm email verification")
            }
        }
    }

    fun resendEmailVerification() {
        val user = auth.currentUser
        if (user == null) {
            _authState.value = AuthState.Error("Please log in again to resend verification email")
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                user.sendEmailVerification().await()
                _authState.value = AuthState.EmailVerificationSent(user.email ?: "")
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Unable to resend verification email")
            }
        }
    }

    fun sendPasswordReset(email: String) {
        if (email.isBlank()) {
            _authState.value = AuthState.Error("Enter your email address first")
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                auth.sendPasswordResetEmail(email.trim()).await()
                _authState.value = AuthState.PasswordResetEmailSent(
                    "Password reset email sent to $email"
                )
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Unable to send reset email")
            }
        }
    }

    fun confirmPasswordReset(oobCode: String, newPassword: String) {
        if (oobCode.isBlank()) {
            _authState.value = AuthState.Error("Invalid reset link. Please request a new one.")
            return
        }
        if (newPassword.length < 6) {
            _authState.value = AuthState.Error("Password must be at least 6 characters")
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                auth.confirmPasswordReset(oobCode, newPassword).await()
                _authState.value = AuthState.PasswordResetSuccess
            } catch (e: Exception) {
                _authState.value = AuthState.Error(
                    when {
                        e.message?.contains("expired", true) == true ->
                            "Reset link expired. Please request a new password reset."
                        e.message?.contains("invalid", true) == true ->
                            "Invalid reset link. Please request a new one."
                        else -> e.localizedMessage ?: "Failed to reset password"
                    }
                )
            }
        }
    }

    fun signOut() {
        auth.signOut()
        _authState.value = AuthState.Idle
    }

    fun resetState() {
        _authState.value = AuthState.Idle
    }
}

sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    object Success : AuthState()
    object PasswordResetSuccess : AuthState()
    data class EmailVerificationSent(val email: String) : AuthState()
    data class EmailVerificationRequired(val email: String) : AuthState()
    data class PasswordResetEmailSent(val message: String) : AuthState()
    data class Error(val message: String) : AuthState()
}
