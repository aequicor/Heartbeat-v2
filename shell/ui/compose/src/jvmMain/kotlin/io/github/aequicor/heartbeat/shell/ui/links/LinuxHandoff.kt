package io.github.aequicor.heartbeat.shell.ui.links

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import java.io.IOException
import java.net.URI
import java.nio.file.Path

/** GIO resolves MIME associations and performs the launch. Never read or execute a desktop entry from the report. */
internal object LinuxHandoff {

    private val gio by lazy { Native.load("gio-2.0", Gio::class.java) }

    fun choose(target: URI, path: Path?) {
        val mime = if (path == null) "x-scheme-handler/https" else contentType(path)
        val list = gio.g_app_info_get_all_for_type(mime)
            ?: throw IOException("Подходящие приложения не найдены")
        try {
            val apps = buildMap {
                visit(list) { app ->
                    val supports = path != null || gio.g_app_info_supports_uris(app)
                    val name = gio.g_app_info_get_display_name(app)
                    if (supports && gio.g_app_info_should_show(app) && '<' !in name) put(name, app)
                }
            }
            val selected = chooseHandler(apps) ?: return
            launch(selected, target)
        } finally {
            visit(list, gio::g_object_unref)
            gio.g_list_free(list)
        }
    }

    private fun launch(selected: Pointer, target: URI) {
        val uri = Native.toByteArray(target.toASCIIString(), "UTF-8")
        Memory(uri.size.toLong()).use { data ->
            data.write(0, uri, 0, uri.size)
            val items = gio.g_list_append(null, data)
            try {
                if (!gio.g_app_info_launch_uris(selected, items, null, null)) {
                    throw IOException("Приложение не открыло ресурс")
                }
            } finally {
                gio.g_list_free(items)
            }
        }
    }

    private fun contentType(path: Path): String {
        val mime = gio.g_content_type_guess(path.toString(), null, 0L, null)
        return try {
            mime.getString(0, "UTF-8")
        } finally {
            gio.g_free(mime)
        }
    }

    private fun visit(list: Pointer, action: (Pointer) -> Unit) {
        var node: Pointer? = list
        while (node != null) {
            action(node.getPointer(0))
            node = node.getPointer(Native.POINTER_SIZE.toLong())
        }
    }

    @Suppress("FunctionNaming") // Native GIO ABI.
    private interface Gio : Library {

        fun g_content_type_guess(file: String, data: Pointer?, size: Long, uncertain: Pointer?): Pointer

        fun g_app_info_get_all_for_type(mime: String): Pointer?

        fun g_app_info_supports_uris(app: Pointer): Boolean

        fun g_app_info_should_show(app: Pointer): Boolean

        fun g_app_info_get_display_name(app: Pointer): String

        fun g_app_info_launch_uris(app: Pointer, uris: Pointer, context: Pointer?, error: Pointer?): Boolean

        fun g_list_append(list: Pointer?, data: Pointer): Pointer

        fun g_list_free(list: Pointer)

        fun g_object_unref(value: Pointer)

        fun g_free(value: Pointer)
    }
}
