package com.example.data.remote

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.HostServerConfig
import com.example.preferences.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.EOFException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HostConnectionReliabilityTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        LootStreamHostClient.clearCachedRoutes()
        val prefs = AppPreferences(app)
        prefs.localHostUrl = ""
        prefs.remoteTailscaleUrl = ""
        prefs.pairingToken = ""
    }

    @Test
    fun scopedTlsAllowlist_allowsPrivateLanAndTailscale_blocksPublicDomains() {
        assertTrue(ApiClient.isLocalOrTailscaleHost("192.168.1.42"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("10.0.0.15"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("172.16.4.9"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("172.31.255.1"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("100.64.0.5"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("100.101.202.33"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("my-pc.tailnet-abc.ts.net"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("localhost"))
        assertTrue(ApiClient.isLocalOrTailscaleHost("mediapc.local"))

        // Public hosts must never receive self-signed TLS bypass
        assertFalse(ApiClient.isLocalOrTailscaleHost("github.com"))
        assertFalse(ApiClient.isLocalOrTailscaleHost("api.themoviedb.org"))
        assertFalse(ApiClient.isLocalOrTailscaleHost("8.8.8.8"))
        assertFalse(ApiClient.isLocalOrTailscaleHost("172.32.0.1"))
        assertFalse(ApiClient.isLocalOrTailscaleHost("100.63.0.1"))
        assertFalse(ApiClient.isLocalOrTailscaleHost(""))
    }

    @Test
    fun activeRouteOverride_rewritesApiUrlsOnlyAndClearsCleanly() {
        val local = "http://192.168.1.50:8765"
        val remote = "http://100.99.88.77:8765"
        ApiClient.registerHostCredentials(local, remote, "tok_123")
        ApiClient.markActiveHostRoute(local, remote, "https://192.168.1.50:8765")

        val resolvedApi = ApiClient.resolveActiveUrl(app, "$local/api/library")
        assertEquals("https://192.168.1.50:8765/api/library", resolvedApi)

        // Non-/api/ paths should not be rewritten
        val untouched = ApiClient.resolveActiveUrl(app, "$local/health")
        assertEquals("$local/health", untouched)

        // Clearing overrides restores original URL immediately
        ApiClient.clearActiveRouteOverrides()
        assertEquals("$local/api/library", ApiClient.resolveActiveUrl(app, "$local/api/library"))
    }

    @Test
    fun errorClassifiers_detectSslResetTimeoutAndProtocolErrors() {
        assertTrue(SSLHandshakeException("Chain validation failed").isOfflineHostError())
        assertTrue(SSLException("Connection closed by peer").isOfflineHostError())
        assertTrue(ProtocolException("unexpected end of stream").isOfflineHostError())
        assertTrue(SocketTimeoutException("connect timed out").isOfflineHostError())
        assertTrue(RuntimeException("connection reset by peer").isOfflineHostError())

        assertTrue(EOFException("unexpected end of stream").isTransientSocketError())
        assertTrue(ProtocolException("stream reset").isTransientSocketError())
        assertTrue(SocketTimeoutException("read timed out").isTransientSocketError())

        assertFalse(IllegalArgumentException("Incorrect pairing PIN").isOfflineHostError())
        assertFalse(IllegalStateException("HTTP 401 Unauthorized").isTransientSocketError())
    }

    @Test
    fun resolveCandidateBaseUrls_expandsHttpAndHttpsVariantsWithoutDuplicates() {
        val server = HostServerConfig(
            id = "srv_1",
            name = "Living Room PC",
            serverUrl = "http://192.168.1.80:8765",
            remoteUrl = "http://100.77.66.55:8765",
            hostPlatform = "Windows",
            accessToken = "tok",
            deviceId = "dev_1",
            serverVersion = "2.1.0",
            lastSyncedAt = 0L,
            itemCount = 0,
            isActive = true
        )

        val candidates = LootStreamHostClient.resolveCandidateBaseUrls(app, server)
        assertTrue(candidates.contains("http://192.168.1.80:8765"))
        assertTrue(candidates.contains("https://192.168.1.80:8765"))
        assertTrue(candidates.contains("http://100.77.66.55:8765"))
        assertTrue(candidates.contains("https://100.77.66.55:8765"))
        assertEquals(candidates.distinct().size, candidates.size)
    }

    @Test
    fun parsePairQrPayload_handlesCustomSchemeAndJsonWithRemoteUrl() {
        val qrScheme = "lootstream://pair?url=https%3A%2F%2F192.168.1.25%3A8765&remoteIp=100.88.77.66&code=123456&name=Studio"
        val parsed = LootStreamHostClient.parsePairQrPayload(qrScheme)
        assertNotNull(parsed)
        assertEquals("https://192.168.1.25:8765", parsed!!.url)
        assertEquals("http://100.88.77.66:8765", parsed.remoteUrl)
        assertEquals("123456", parsed.code)
        assertEquals("Studio", parsed.name)
    }
}
