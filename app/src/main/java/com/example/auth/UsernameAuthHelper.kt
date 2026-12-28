package com.example.auth

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val TAG = "UsernameAuth"
private const val VIRTUAL_DOMAIN = "pulse.app"
private val USERNAME_REGEX = Regex("^[a-z0-9._]{3,24}$")

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun normalizeUsername(raw: String): String =
    raw.trim().lowercase().removePrefix("@")

fun validateUsername(raw: String): String? {
    val clean = normalizeUsername(raw)
    return when {
        clean.length < 3 -> "Username must be at least 3 characters."
        clean.length > 24 -> "Username can be at most 24 characters."
        !USERNAME_REGEX.matches(clean) -> "Use only lowercase letters, numbers, dots (.), or underscores (_)."
        else -> null
    }
}

fun toVirtualEmail(username: String): String =
    "${normalizeUsername(username)}@$VIRTUAL_DOMAIN"

fun extractPrivateUsername(email: String?): String =
    email?.substringBefore("@")?.let(::normalizeUsername).orEmpty()

suspend fun signInWithUsername(
    rawUsername: String,
    password: String,
): Result<FirebaseUser> {
    val usernameError = validateUsername(rawUsername)
    if (usernameError != null) return Result.failure(IllegalArgumentException(usernameError))
    if (password.length < 6) {
        return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
    }

    return try {
        val virtualEmail = toVirtualEmail(rawUsername)
        val result = Firebase.auth.signInWithEmailAndPassword(virtualEmail, password).await()
        val user = result.user
            ?: return Result.failure(IllegalStateException("Could not complete sign-in."))
        Result.success(user)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Username sign-in failed", e)
        Result.failure(Exception(mapAuthErrorMessage(e, isSignUp = false)))
    }
}

suspend fun registerWithUsername(
    rawUsername: String,
    password: String,
    optionalDisplayName: String,
): Result<FirebaseUser> {
    val usernameError = validateUsername(rawUsername)
    if (usernameError != null) return Result.failure(IllegalArgumentException(usernameError))
    if (password.length < 6) {
        return Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
    }
    val cleanPublicName = optionalDisplayName.trim().ifBlank { "Pulse Member" }.take(40)

    return try {
        val virtualEmail = toVirtualEmail(rawUsername)
        val result = Firebase.auth.createUserWithEmailAndPassword(virtualEmail, password).await()
        val user = result.user
            ?: return Result.failure(IllegalStateException("Could not create account."))
        // Set ONLY the public optional display name (never the private username!)
        try {
            val profileUpdate = UserProfileChangeRequest.Builder()
                .setDisplayName(cleanPublicName)
                .build()
            user.updateProfile(profileUpdate).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to update display name after sign-up", e)
        }
        Result.success(user)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Username registration failed", e)
        Result.failure(Exception(mapAuthErrorMessage(e, isSignUp = true)))
    }
}

fun signOutUser() {
    Firebase.auth.signOut()
}

private fun mapAuthErrorMessage(e: Exception, isSignUp: Boolean): String {
    if (e is FirebaseAuthUserCollisionException) {
        return "This username is already taken. Please pick a different username."
    }
    if (e is FirebaseAuthInvalidUserException || e is FirebaseAuthInvalidCredentialsException) {
        return if (isSignUp) {
            "Invalid username or password format."
        } else {
            "Incorrect username or password."
        }
    }
    if (e is FirebaseAuthException) {
        return when (e.errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" -> "This username is already taken. Please pick a different username."
            "ERROR_WEAK_PASSWORD" -> "Password must be at least 6 characters."
            "ERROR_OPERATION_NOT_ALLOWED" -> "Enable Email/Password in Firebase Console (project: gen-lang-client-0675218252 → Authentication → Sign-in method → Email/Password → Enable)."
            "ERROR_NETWORK_REQUEST_FAILED" -> "Network error. Check your internet connection."
            "ERROR_TOO_MANY_REQUESTS" -> "Too many attempts. Please wait a moment and try again."
            else -> if (e.message?.contains("operation is not allowed", ignoreCase = true) == true) {
                "Enable Email/Password in Firebase Console (project: gen-lang-client-0675218252 → Authentication → Sign-in method → Email/Password → Enable)."
            } else {
                e.localizedMessage ?: "Authentication failed. Please try again."
            }
        }
    }
    if (e.message?.contains("operation is not allowed", ignoreCase = true) == true) {
        return "Enable Email/Password in Firebase Console (project: gen-lang-client-0675218252 → Authentication → Sign-in method → Email/Password → Enable)."
    }
    return e.localizedMessage ?: "Authentication failed. Please try again."
}
