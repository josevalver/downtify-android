package com.henriquesebastiao.downtify.core.network.github

import java.io.IOException
import okhttp3.Interceptor

/**
 * Blocks requests and responses whose scheme is not HTTPS or whose host is not in [hosts].
 * Installed as a network interceptor so every redirect hop is checked.
 */
class HostAllowlistInterceptor(private val hosts: Set<String>) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
        val request = chain.request()
        val url = request.url
        if (url.scheme != "https") {
            throw IOException("Scheme not allowed: ${url.scheme}")
        }
        if (url.host !in hosts) {
            throw IOException("Host not allowed: ${url.host}")
        }
        val response = chain.proceed(request)
        val responseUrl = response.request.url
        if (responseUrl.scheme != "https") {
            response.close()
            throw IOException("Redirected to non-https scheme: ${responseUrl.scheme}")
        }
        if (responseUrl.host !in hosts) {
            response.close()
            throw IOException("Redirected to host not allowed: ${responseUrl.host}")
        }
        return response
    }
}
