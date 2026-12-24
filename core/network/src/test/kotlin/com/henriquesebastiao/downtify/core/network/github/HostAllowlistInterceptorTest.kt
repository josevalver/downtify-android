package com.henriquesebastiao.downtify.core.network.github

import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import okhttp3.Authenticator
import okhttp3.Cache
import okhttp3.Call
import okhttp3.CertificatePinner
import okhttp3.Connection
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Test

class HostAllowlistInterceptorTest {

    private val interceptor = HostAllowlistInterceptor(setOf("api.github.com", "github.com"))

    @Test
    fun httpsAllowedHostIsProceeds() {
        val request = request("https://api.github.com/repos/x/releases/latest")
        val chain = FakeChain(request) {
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_2)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }
        interceptor.intercept(chain)
        assertTrue(chain.proceeded)
    }

    @Test(expected = IOException::class)
    fun httpSchemeIsRejected() {
        val chain = FakeChain(request("http://api.github.com/foo")) { throw AssertionError("should not proceed") }
        interceptor.intercept(chain)
    }

    @Test(expected = IOException::class)
    fun httpsDisallowedHostIsRejected() {
        val chain = FakeChain(request("https://evil.com/foo")) { throw AssertionError("should not proceed") }
        interceptor.intercept(chain)
    }

    @Test(expected = IOException::class)
    fun httpsRedirectToDisallowedHostIsRejected() {
        val firstRequest = request("https://api.github.com/foo")
        val redirectRequest = request("https://evil.com/bar")
        val chain = FakeChain(firstRequest) {
            Response.Builder()
                .request(redirectRequest)
                .protocol(Protocol.HTTP_2)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }
        interceptor.intercept(chain)
    }

    @Test(expected = IOException::class)
    fun httpsRedirectToHttpIsRejected() {
        val firstRequest = request("https://api.github.com/foo")
        val redirectRequest = request("http://github.com/bar")
        val chain = FakeChain(firstRequest) {
            Response.Builder()
                .request(redirectRequest)
                .protocol(Protocol.HTTP_2)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }
        interceptor.intercept(chain)
    }

    private fun request(url: String): Request = Request.Builder().url(url).build()

    private class FakeChain(private val initialRequest: Request, private val onProceed: (Request) -> Response) :
        Interceptor.Chain {
        var proceeded = false

        override fun request(): Request = initialRequest
        override fun proceed(request: Request): Response {
            proceeded = true
            return onProceed(request)
        }

        override fun connection(): Connection? = null
        override fun call(): Call = throw NotImplementedError()
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this

        override fun withDns(dns: Dns): Interceptor.Chain = this
        override fun withSocketFactory(socketFactory: SocketFactory): Interceptor.Chain = this
        override fun withRetryOnConnectionFailure(retryOnConnectionFailure: Boolean): Interceptor.Chain = this
        override fun withAuthenticator(authenticator: Authenticator): Interceptor.Chain = this
        override fun withCookieJar(cookieJar: CookieJar): Interceptor.Chain = this
        override fun withCache(cache: Cache?): Interceptor.Chain = this
        override fun withProxy(proxy: Proxy?): Interceptor.Chain = this
        override fun withProxySelector(proxySelector: ProxySelector): Interceptor.Chain = this
        override fun withProxyAuthenticator(proxyAuthenticator: Authenticator): Interceptor.Chain = this
        override fun withSslSocketFactory(
            sslSocketFactory: SSLSocketFactory?,
            x509TrustManager: X509TrustManager?,
        ): Interceptor.Chain = this

        override fun withHostnameVerifier(hostnameVerifier: HostnameVerifier): Interceptor.Chain = this
        override fun withCertificatePinner(certificatePinner: CertificatePinner): Interceptor.Chain = this
        override fun withConnectionPool(connectionPool: ConnectionPool): Interceptor.Chain = this

        override val followSslRedirects: Boolean get() = true
        override val followRedirects: Boolean get() = true
        override val dns: Dns get() = Dns.SYSTEM
        override val socketFactory: SocketFactory get() = SocketFactory.getDefault()
        override val retryOnConnectionFailure: Boolean get() = true
        override val authenticator: Authenticator get() = Authenticator.NONE
        override val cookieJar: CookieJar get() = CookieJar.NO_COOKIES
        override val cache: Cache? get() = null
        override val proxy: Proxy? get() = null
        override val proxySelector: ProxySelector get() = ProxySelector.getDefault()
        override val proxyAuthenticator: Authenticator get() = Authenticator.NONE
        override val sslSocketFactoryOrNull: SSLSocketFactory? get() = null
        override val x509TrustManagerOrNull: X509TrustManager? get() = null
        override val hostnameVerifier: HostnameVerifier get() = HostnameVerifier { _, _ -> true }
        override val certificatePinner: CertificatePinner get() = CertificatePinner.DEFAULT
        override val connectionPool: ConnectionPool get() = ConnectionPool()
        override val eventListener: EventListener get() = EventListener.NONE
    }
}
