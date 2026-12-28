package org.apagar.shared.domain.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidAuthCallbackTest {

    @Test
    fun fragmentErrorIsQueuedAndConsumedOnce() {
        AndroidAuthBrowserBridge.handleCallbackUri(
            "org.apagar://auth/callback#error=access_denied&error_code=otp_expired&error_description=private",
        )
        assertEquals(AuthCallbackError("otp_expired", null), readAuthCallbackError())
        assertNull(readAuthCallbackError())
    }

    @Test
    fun liveErrorListenerReceivesQueryError() {
        val errors = mutableListOf<AuthCallbackError>()
        val remove = addAuthErrorListener { errors.add(it) }
        try {
            AndroidAuthBrowserBridge.handleCallbackUri("org.apagar://auth/callback?error=access_denied")
        } finally {
            remove()
        }
        assertEquals(listOf(AuthCallbackError("access_denied", null)), errors)
        assertNull(readAuthCallbackError())
    }

    @Test
    fun codeOnlyCallbackQueuesMissingVerifierError() {
        AndroidAuthBrowserBridge.handleCallbackUri("org.apagar://auth/callback?code=demo")
        assertEquals("android_missing_verifier", readAuthCallbackError()?.code)
        assertNull(readAuthCallbackError())
    }

    @Test
    fun listenerUnregisteringInsideDeliveryIsNotQueued() {
        var calls = 0
        lateinit var remove: () -> Unit
        remove = AndroidAuthBrowserBridge.addListener {
            calls++
            remove()
        }
        try {
            AndroidAuthBrowserBridge.handleCallbackUri("org.apagar://auth/callback#access_token=fixture")
            assertEquals(1, calls)
            assertNull(readAuthCallbackAccessToken())
        } finally {
            remove()
        }
    }

    @Test
    fun unrelatedUriIsIgnored() {
        AndroidAuthBrowserBridge.handleCallbackUri("https://other.example/callback?error=access_denied")
        assertNull(readAuthCallbackError())
    }

    @Test
    fun unknownErrorDoesNotReflectRawDescription() {
        AndroidAuthBrowserBridge.handleCallbackUri(
            "org.apagar://auth/callback?error=something_weird&error_description=private",
        )
        val error = readAuthCallbackError()
        assertEquals("provider_error", error?.code)
        assertEquals("No se pudo completar el acceso. Vuelve a intentarlo.", error?.description)
    }
}
