package org.apagar.shared.presentation

import androidx.compose.runtime.staticCompositionLocalOf

sealed interface GoogleSignInResult {
    class Token(val idToken: String, val nonce: String) : GoogleSignInResult
    data object Cancelled : GoogleSignInResult
    data object Unavailable : GoogleSignInResult
    data class Failure(val message: String) : GoogleSignInResult
}

fun interface GoogleSignIn {
    suspend fun request(): GoogleSignInResult
}

val LocalGoogleSignIn = staticCompositionLocalOf<GoogleSignIn?> { null }
