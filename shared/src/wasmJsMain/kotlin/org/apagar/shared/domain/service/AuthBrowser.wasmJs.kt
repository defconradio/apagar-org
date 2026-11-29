package org.apagar.shared.domain.service

import kotlinx.browser.localStorage
import kotlinx.browser.window

actual fun launchAuthRedirect(url: String) {
    window.location.href = url
}

actual fun readAuthCallbackAccessToken(): String? {
    val hash = window.location.hash
    if (hash.startsWith("#") && hash.contains("access_token=")) {
        val params = hash.removePrefix("#")
            .split("&")
            .mapNotNull {
                val parts = it.split("=", limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }
            .toMap()

        val accessToken = params["access_token"]
        if (!accessToken.isNullOrBlank()) {
            saveAuthAccessToken(accessToken)
            window.history.replaceState(null, "", window.location.pathname)
            return accessToken
        }
    }

    return localStorage.getItem("sb_access_token")
}

actual fun saveAuthAccessToken(token: String) {
    localStorage.setItem("sb_access_token", token)
}

actual fun clearAuthAccessToken() {
    localStorage.removeItem("sb_access_token")
}

actual fun getBrowserOrigin(): String = window.location.origin
