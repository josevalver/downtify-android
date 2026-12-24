package com.henriquesebastiao.downtify.core.network.github

import java.io.File
import java.security.KeyStore
import javax.net.ssl.X509TrustManager
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSecurityTest {

    @Test
    fun updateClientUsesOnlyModernTls() {
        val client = UpdateSecurity.applyTo(OkHttpClient.Builder()).build()
        assertEquals(listOf(ConnectionSpec.MODERN_TLS), client.connectionSpecs)
    }

    @Test
    fun systemTrustManagerRejectsAppSigningCertificate() {
        val trustManager = UpdateSecurity.systemTrustManager()
        val appCert = loadDebugCertificate()
        val trusted = trustManager.acceptedIssuers.any { issuer ->
            issuer.encoded.contentEquals(appCert.encoded)
        }
        assertFalse("App signing certificate must not be in the system trust anchors", trusted)
    }

    private fun loadDebugCertificate(): java.security.cert.X509Certificate {
        val projectRoot = File(checkNotNull(System.getProperty("user.dir"))).parentFile?.parentFile
            ?: error("Could not locate project root")
        val keystoreFile = File(projectRoot, "keystores/debug.keystore")
        assertTrue("Debug keystore not found at ${keystoreFile.absolutePath}", keystoreFile.exists())
        val keystore = KeyStore.getInstance(KeyStore.getDefaultType())
        keystoreFile.inputStream().use { stream ->
            keystore.load(stream, "android".toCharArray())
        }
        return keystore.getCertificate("downtifydebug") as java.security.cert.X509Certificate
    }
}
