package io.github.aequicor.heartbeat.features.mcp.data.http

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

internal class McpHttpDestination private constructor(
    val url: HttpUrl,
    val allowLocalAddresses: Boolean,
) {

    fun dns(upstream: Dns): Dns = Dns { hostname ->
        if (hostname != url.host) throw DeniedMcpRouteException()
        val results = upstream.lookup(hostname)
        if (results.isEmpty() || results.any { !allows(it) }) throw DeniedMcpRouteException()
        results
    }

    fun newClientBuilder(upstream: Dns = Dns.SYSTEM): OkHttpClient.Builder = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .dns(dns(upstream))
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .addNetworkInterceptor { chain ->
            val address = chain.connection()?.route()?.socketAddress?.address
            if (address == null || !allows(address)) throw DeniedMcpRouteException()
            chain.proceed(chain.request())
        }

    fun allows(address: InetAddress): Boolean {
        if (address.isLoopbackAddress) return allowLocalAddresses
        if (!url.isHttps) return false
        return when (address) {
            is Inet4Address -> allowsIpv4(address)
            is Inet6Address -> allowsIpv6(address)
            else -> false
        }
    }

    @Suppress("MagicNumber") // Address ranges are defined by the IPv4 registry.
    private fun allowsIpv4(address: Inet4Address): Boolean {
        val (first, second, third) = address.address.map { it.toInt() and 0xff }
        if (first == 10 || first == 172 && second in 16..31 || first == 192 && second == 168) {
            return allowLocalAddresses
        }
        return when (first) {
            0, 127, 169, in 224..255 -> false
            100 -> second !in 64..127
            192 -> !(second == 0 && (third == 0 || third == 2)) && !(second == 88 && third == 99)
            198 -> second != 18 && second != 19 && !(second == 51 && third == 100)
            203 -> second != 0 || third != 113
            else -> true
        }
    }

    @Suppress("MagicNumber") // Global unicast and IANA special-purpose IPv6 prefixes.
    private fun allowsIpv6(address: Inet6Address): Boolean {
        val (first, second, third, fourth) = address.address.map { it.toInt() and 0xff }
        if (first and 0xfe == 0xfc) return allowLocalAddresses
        if (first !in 0x20..0x3f) return false
        if (first == 0x20 && second == 0x02) return false
        if (first == 0x20 && second == 0x01 && (third < 0x02 || third == 0x0d && fourth == 0xb8)) return false
        return first != 0x3f || second != 0xff
    }

    companion object {

        fun parse(value: String, allowLocalAddresses: Boolean): McpHttpDestination {
            val uri = try {
                URI(value)
            } catch (_: URISyntaxException) {
                throw McpHttpException.InvalidEndpoint()
            }
            val url = value.toHttpUrlOrNull() ?: throw McpHttpException.InvalidEndpoint()
            if (uri.rawAuthority.isNullOrEmpty() || uri.rawUserInfo != null || url.username.isNotEmpty() ||
                url.password.isNotEmpty() || url.fragment != null || uri.rawAuthority.contains('%') ||
                uri.rawAuthority.contains('@') || uri.rawAuthority.contains('\\')
            ) {
                throw McpHttpException.InvalidEndpoint()
            }
            val destination = McpHttpDestination(url, allowLocalAddresses)
            val literal = url.host.contains(':') || url.host.all { it.isDigit() || it == '.' }
            if (literal) {
                val address = try {
                    InetAddress.ofLiteral(url.host)
                } catch (_: IllegalArgumentException) {
                    throw McpHttpException.InvalidEndpoint()
                }
                if (!destination.allows(address)) throw McpHttpException.DestinationDenied()
            }
            if (!url.isHttps && !allowLocalAddresses) throw McpHttpException.DestinationDenied()
            return destination
        }
    }

    class DeniedMcpRouteException : UnknownHostException("The MCP endpoint address is not permitted")
}
