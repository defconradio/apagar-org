package org.apagar.shared.domain.service

actual fun launchAuthRedirect(url: String) = Unit
actual fun readAuthCallbackAccessToken(): String? = null
actual fun saveAuthAccessToken(token: String) = Unit
actual fun clearAuthAccessToken() = Unit
actual fun getBrowserOrigin(): String = ""
