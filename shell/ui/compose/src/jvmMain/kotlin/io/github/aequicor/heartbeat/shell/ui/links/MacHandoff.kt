package io.github.aequicor.heartbeat.shell.ui.links

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.mac.CoreFoundation.CFArrayRef
import com.sun.jna.platform.mac.CoreFoundation.CFStringRef
import com.sun.jna.platform.mac.CoreFoundation.CFTypeRef
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path

/** LaunchServices returns actual installed bundles for a URL scheme or document type. */
internal object MacHandoff {

    private const val AllRoles = -1
    private const val PosixPath = 0L
    private val services by lazy {
        Native.load("/System/Library/Frameworks/CoreServices.framework/CoreServices", LaunchServices::class.java)
    }
    private val foundation by lazy {
        Native.load("/System/Library/Frameworks/CoreFoundation.framework/CoreFoundation", Urls::class.java)
    }
    private val roots = listOf(
        Path.of("/Applications"),
        Path.of("/System/Applications"),
        Path.of("/System/Library/CoreServices"),
        Path.of("/System/Volumes/Preboot/Cryptexes/App/System/Applications"),
        Path.of(System.getProperty("user.home"), "Applications"),
    )

    fun choose(target: URI) {
        val app = chooseHandler(handlers(target)) ?: return
        require(installed(app) == app)
        DesktopHandoff.command(listOf("/usr/bin/open", "-a", app.toString(), target.toASCIIString()))
    }

    internal fun handlers(target: URI): Map<String, Path> {
        val url = CFStringRef.createCFString(target.toASCIIString()).owned {
            foundation.CFURLCreateWithString(null, it, null)
        } ?: throw IOException("Не удалось определить адрес")
        val urls = url.owned { services.LSCopyApplicationURLsForURL(it, AllRoles) } ?: return mapOf()
        return urls.owned { list ->
            buildMap {
                for (index in 0 until list.count) {
                    val file = foundation.CFURLCopyFileSystemPath(list.getValueAtIndex(index), PosixPath)
                    val app = file?.owned { installed(Path.of(it.stringValue())) } ?: continue
                    val label = app.fileName.toString().removeSuffix(".app")
                    put(label, app)
                }
            }
        }
    }

    private fun installed(bundle: Path): Path? = try {
        val app = bundle.toRealPath()
        val named = app.fileName.toString().endsWith(".app", true) && '<' !in app.toString()
        app.takeIf { named && roots.any(app::startsWith) && Files.isRegularFile(app.resolve("Contents/Info.plist")) }
    } catch (_: IOException) {
        null
    }

    private inline fun <T : CFTypeRef, R> T.owned(use: (T) -> R): R =
        try {
            use(this)
        } finally {
            release()
        }

    @Suppress("FunctionNaming") // JNA methods must match the exported symbols.
    private interface LaunchServices : Library {

        fun LSCopyApplicationURLsForURL(url: CFTypeRef, roles: Int): CFArrayRef?
    }

    @Suppress("FunctionNaming") // JNA methods must match the exported symbols.
    private interface Urls : Library {

        fun CFURLCreateWithString(allocator: Pointer?, text: CFStringRef, base: Pointer?): CFTypeRef?

        fun CFURLCopyFileSystemPath(url: Pointer, style: Long): CFStringRef?
    }
}
