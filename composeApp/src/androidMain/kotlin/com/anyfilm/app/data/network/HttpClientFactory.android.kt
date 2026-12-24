package com.anyfilm.app.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * OkHttp DNS backed by [DohResolver] for the provider selected in Profile
 * (Cloudflare when nothing was chosen yet). Choosing Off keeps the system
 * resolver. A DoH failure fails closed instead of silently falling back to
 * plaintext system DNS, matching the iOS CONNECT proxy behaviour.
 */
internal object AndroidDohDns : Dns {
    private val ipv4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    override fun lookup(hostname: String): List<InetAddress> {
        if (ipv4.matches(hostname) || hostname.contains(':')) return Dns.SYSTEM.lookup(hostname)
        if (hostname.equals("localhost", ignoreCase = true) || hostname.endsWith(".local", ignoreCase = true)) {
            return Dns.SYSTEM.lookup(hostname)
        }
        val provider = savedDohProviderOrNull() ?: DohProvider.Cloudflare
        if (provider == DohProvider.Off) return Dns.SYSTEM.lookup(hostname)
        val ip = try {
            runBlocking { DohResolver.resolve(hostname, provider) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: throw UnknownHostException("DoH gagal untuk $hostname (${provider.label})")
        return listOf(InetAddress.getByName(ip))
    }
}

/** Shared OkHttp client for background downloads (same DoH policy, longer read timeout). */
internal fun buildDownloadHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .dns(AndroidDohDns)
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .build()

actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 20_000
    }
    engine {
        dns = AndroidDohDns
        config {
            connectTimeout(15, TimeUnit.SECONDS)
            readTimeout(20, TimeUnit.SECONDS)
            writeTimeout(20, TimeUnit.SECONDS)
            retryOnConnectionFailure(true)
        }
    }
}
