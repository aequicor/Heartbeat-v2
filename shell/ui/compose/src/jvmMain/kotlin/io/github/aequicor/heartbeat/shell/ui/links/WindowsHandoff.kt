package io.github.aequicor.heartbeat.shell.ui.links

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.platform.win32.COM.COMUtils
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.WinNT.HRESULT
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.net.URI
import java.nio.file.Path

internal object WindowsHandoff {

    private const val Execute = 0x04
    private const val UrlProtocol = 0x40
    private const val FileIsUri = 0x80
    private val shell by lazy { Native.load("shell32", Shell::class.java) }

    fun choose(target: URI, path: Path?) = withCom {
        val info = OpenAsInfo().apply {
            file = WString(path?.toString() ?: target.toASCIIString())
            association = if (path == null) WString("https") else null
            flags = if (path == null) Execute or UrlProtocol or FileIsUri else Execute
        }
        val result = shell.SHOpenWithDialog(null, info)
        if (result.toInt() != 0x800704C7.toInt() && result.toInt() != 0x80004004.toInt()) {
            COMUtils.checkRC(result)
        }
    }

    fun reveal(path: Path) = withCom {
        val item = PointerByReference()
        COMUtils.checkRC(shell.SHParseDisplayName(WString(path.toString()), null, item, 0, null))
        try {
            COMUtils.checkRC(shell.SHOpenFolderAndSelectItems(checkNotNull(item.value), 0, null, 0))
        } finally {
            Ole32.INSTANCE.CoTaskMemFree(item.value)
        }
    }

    private fun withCom(block: () -> Unit) {
        val ole = Ole32.INSTANCE
        val result = ole.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED)
        val changedMode = result.toInt() == 0x80010106.toInt()
        if (!changedMode) COMUtils.checkRC(result)
        try {
            block()
        } finally {
            if (!changedMode) ole.CoUninitialize()
        }
    }

    @Structure.FieldOrder("file", "association", "flags")
    class OpenAsInfo : Structure() {

        @JvmField
        var file: WString? = null

        @JvmField
        var association: WString? = null

        @JvmField
        var flags: Int = 0
    }

    @Suppress("FunctionNaming") // JNA methods must match the exported symbols.
    private interface Shell : StdCallLibrary {

        fun SHOpenWithDialog(owner: Pointer?, info: OpenAsInfo): HRESULT

        fun SHParseDisplayName(
            name: WString,
            context: Pointer?,
            item: PointerByReference,
            attributes: Int,
            actual: Pointer?,
        ): HRESULT

        fun SHOpenFolderAndSelectItems(item: Pointer, count: Int, children: Pointer?, flags: Int): HRESULT
    }
}
