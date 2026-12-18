package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.aequicor.heartbeat.navigation.compose.ExternalFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import java.net.URLDecoder
import java.net.UnknownHostException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runInterruptible
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image

internal class MarkdownMedia(
    private val project: String?,
    private val dispatchers: SkillDispatchers,
    private val saved: Map<String, String>? = null,
) {

    fun forReport(images: Map<String, String>) = MarkdownMedia(project, dispatchers, images)

    fun isSaved(target: String): Boolean = !saved?.get(target).isNullOrEmpty()

    fun isPicture(target: String): Boolean = target in saved.orEmpty() || safely {
        localPath(target)?.fileName?.toString()?.substringAfterLast('.', "")?.lowercase() in ImageTypes
    } == true

    suspend fun image(target: String): ImageBitmap? = runInterruptible(dispatchers.io) {
        safely {
            val bytes = when {
                target.startsWith("data:", ignoreCase = true) -> embeddedImage(target)
                // A saved report must never read an overwritten path from another repeat.
                saved != null -> {
                    val png = saved[target] ?: return@safely null
                    if (png.isNotEmpty()) {
                        Base64.getDecoder().decode(png)
                    } else {
                        localImageBytes(target) ?: return@safely null
                    }
                }
                else -> localImageBytes(target) ?: return@safely null
            }
            decode(bytes, stored = isSaved(target))
        }
    }

    // Rendering an agent's report must never contact a host without an explicit click.
    suspend fun remoteImage(target: String): ImageBitmap? = runInterruptible(dispatchers.io) {
        safely {
            val url = web(target)?.toHttpUrlOrNull() ?: return@safely null
            val request = Request.Builder().url(url).header("Accept", "image/*").build()
            val bytes = Remote.client.newCall(request).execute().use { response ->
                val body = response.body
                require(response.isSuccessful && body.contentType()?.type == "image")
                require(body.contentLength() <= MaxBytes)
                body.byteStream().boundedBytes()
            }
            decode(bytes)
        }
    }

    private fun localImageBytes(target: String): ByteArray? {
        val file = resolve(target) ?: return null
        require(Files.size(file) <= MaxBytes)
        return Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use { it.boundedBytes() }
    }

    suspend fun externalFile(target: String): ExternalFile? = runInterruptible(dispatchers.io) {
        safely {
            resolve(target)?.let { path -> ExternalFile(path.toUri().toASCIIString(), path.fileName.toString()) }
        }
    }

    private fun resolve(target: String): Path? {
        val path = localPath(target) ?: return null
        val folder = project?.takeIf { it.isNotBlank() }?.let { Path.of(it) }?.takeIf { it.isAbsolute }
        val roots = buildList {
            if (folder != null) add(folder)
            if (path.isAbsolute) {
                add(Path.of(System.getProperty("java.io.tmpdir")))
                System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let { home ->
                    Path.of(home).takeIf { it.isAbsolute }?.let { add(it.resolve(".qwen").resolve("tmp")) }
                }
                if (File.separatorChar == '/') addAll(listOf(Path.of("/tmp"), Path.of("/private/tmp")))
            }
        }
        return roots.firstNotNullOfOrNull { root ->
            val candidate = root.resolve(path)
            if (!candidate.startsWith(root)) return@firstNotNullOfOrNull null
            val actual = candidate.toRealPath()
            actual.takeIf { it.startsWith(root.toRealPath()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
        }
    }

    private object Remote {

        private const val TimeoutSeconds = 12L

        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(TimeoutSeconds, TimeUnit.SECONDS)
            .dns(Dns { host ->
                Dns.SYSTEM.lookup(host).also { results ->
                    if (results.any { !publicAddress(it) }) throw UnknownHostException()
                }
            })
            .addInterceptor { chain ->
                // OkHttp can skip DNS for literal addresses.
                val host = chain.request().url.host
                if (host.contains(':') || host.all { it.isDigit() || it == '.' }) {
                    if (!publicAddress(InetAddress.ofLiteral(host))) throw UnknownHostException()
                }
                chain.proceed(chain.request())
            }
            .build()

        @Suppress("MagicNumber") // Global unicast IPv6 addresses, excluding special-purpose networks.
        private fun publicAddress(address: InetAddress): Boolean {
            val bytes = address.address.map { it.toInt() and 0xff }
            val (a, b, c) = bytes
            if (address is Inet4Address) return !address.isSiteLocalAddress && publicIpv4(a, b, c)
            return when {
                a !in 0x20..0x3f -> false
                a == 0x20 && b == 0x02 -> false
                a == 0x20 && b == 0x01 -> c >= 0x02 && !(c == 0x0d && bytes[3] == 0xb8)
                else -> a != 0x3f || b != 0xff
            }
        }

        @Suppress("MagicNumber") // Special-purpose IPv4 address prefixes.
        private fun publicIpv4(a: Int, b: Int, c: Int): Boolean = when (a) {
            0, 127, in 224..255 -> false
            100 -> b !in 64..127
            169 -> b != 254
            192 -> b != 0 && !(b == 88 && c == 99)
            198 -> b !in 18..19 && !(b == 51 && c == 100)
            203 -> b != 0 || c != 113
            else -> true
        }
    }

    companion object {

        fun web(target: String): String? = safely {
            if (!target.startsWith("https://", true) && !target.startsWith("http://", true)) return@safely null
            require(target.none(Char::isISOControl) && '\\' !in target)
            val uri = URI.create(target.replace(" ", "%20"))
            val authority = requireNotNull(uri.rawAuthority)
            require('@' !in authority && '%' !in authority && uri.rawUserInfo == null)
            target.toHttpUrlOrNull()?.toString()
        }

        fun isLocal(target: String): Boolean = safely { localPath(target) != null } ?: false

        private fun localPath(target: String): Path? {
            if (target.startsWith("data:", true) || target.isBlank() || target.any(Char::isISOControl)) return null
            val raw = target.substringBefore('#').substringBefore('?')
            val fileUri = raw.startsWith("file:", ignoreCase = true)
            val decoded = if (fileUri) {
                val uri = URI.create(raw.replace(" ", "%20"))
                require(uri.rawAuthority == null)
                requireNotNull(uri.path).removePrefixForWindows()
            } else {
                URLDecoder.decode(raw.replace("+", "%2B"), Charsets.UTF_8)
            }
            require(decoded.isNotBlank() && decoded.none(Char::isISOControl))
            require(!decoded.replace('\\', '/').startsWith("//"))
            val local = Path.of(decoded)
            require(local.none { ':' in it.toString() || it.toString() == ".." })
            require(local.isAbsolute || (!fileUri && local.root == null))
            return local.normalize().takeIf { it.fileName?.toString()?.isNotBlank() == true }
        }

        private fun String.removePrefixForWindows(): String =
            if (File.separatorChar == '\\' && Regex("^/[a-zA-Z]:/").containsMatchIn(this)) drop(1) else this
    }
}

private const val MaxBytes = 8 * 1024 * 1024
private const val MaxEncodedLength = MaxBytes * 4 / 3 + 128
private const val MaxDimension = 8192
private const val MaxPixels = 16L * 1024 * 1024
private val ImageTypes = setOf("png", "jpg", "jpeg", "gif", "bmp", "webp")
private val DataHeader = Regex("data:image/(png|jpeg|gif|bmp|webp);base64", RegexOption.IGNORE_CASE)

private fun embeddedImage(target: String): ByteArray {
    require(target.length <= MaxEncodedLength && DataHeader.matches(target.substringBefore(',')))
    return Base64.getDecoder().decode(target.substringAfter(','))
}

private fun InputStream.boundedBytes(): ByteArray = readNBytes(MaxBytes + 1).also { require(it.size <= MaxBytes) }

private fun decode(bytes: ByteArray, stored: Boolean = false): ImageBitmap {
    require(bytes.isNotEmpty() && (stored || bytes.size <= MaxBytes))
    Data.makeFromBytes(bytes).use { data ->
        Codec.makeFromData(data).use { codec ->
            require(codec.width in 1..MaxDimension && codec.height in 1..MaxDimension)
            require(codec.width.toLong() * codec.height <= MaxPixels)
        }
    }
    return Image.makeFromEncoded(bytes).use { it.toComposeImageBitmap() }
}

private inline fun <T> safely(block: () -> T?): T? = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: IOException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
} catch (_: UnsupportedOperationException) {
    null
} catch (_: SecurityException) {
    null
}
