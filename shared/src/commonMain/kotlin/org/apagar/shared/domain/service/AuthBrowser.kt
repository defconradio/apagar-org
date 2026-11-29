package org.apagar.shared.domain.service

expect fun launchAuthRedirect(url: String)
expect fun getBrowserOrigin(): String
expect fun readAuthCallbackAccessToken(): String?
expect fun saveAuthAccessToken(token: String)
expect fun clearAuthAccessToken()
