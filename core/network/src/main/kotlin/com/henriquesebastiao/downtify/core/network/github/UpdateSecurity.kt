package com.henriquesebastiao.downtify.core.network.github

import java.security.KeyStore
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient

/**
 * Builds an OkHttp client that does not inherit the app-wide network security config.
 *
 * The app config allows cleartext and user-installed CAs for the self-hosted server.
 * The update client must talk only to GitHub over TLS and trust only the system's default
 * certificate authorities.
 */
object UpdateSecurity {

    /** Applies TLS-only connection specs and the system-only trust manager to [builder]. */
    fun applyTo(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .sslSocketFactory(systemSslContext().socketFactory, systemTrustManager())

    /** Returns an SSL context whose trust anchors are only the system's default CAs. */
    fun systemSslContext(): SSLContext = SSLContext.getInstance("TLS").apply {
        init(null, arrayOf(systemTrustManager()), null)
    }

    /** Returns a trust manager that only trusts the system's default certificate authorities. */
    fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }
}
