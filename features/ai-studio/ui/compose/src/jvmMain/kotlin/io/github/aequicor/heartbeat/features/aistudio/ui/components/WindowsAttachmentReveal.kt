package io.github.aequicor.heartbeat.features.aistudio.ui.components

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.COM.COMUtils
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.WinNT.HRESULT
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import java.nio.file.Path

internal fun revealWindowsAttachment(path: Path) {
    val ole = Ole32.INSTANCE
    val apartment = ole.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED)
    val alreadyInitializedWithAnotherModel = apartment.toInt() == 0x80010106.toInt()
    if (!alreadyInitializedWithAnotherModel) COMUtils.checkRC(apartment)
    try {
        val shell = windowsAttachmentShell
        val item = PointerByReference()
        COMUtils.checkRC(shell.SHParseDisplayName(WString(path.toString()), null, item, 0, null))
        try {
            COMUtils.checkRC(shell.SHOpenFolderAndSelectItems(checkNotNull(item.value), 0, null, 0))
        } finally {
            ole.CoTaskMemFree(item.value)
        }
    } finally {
        if (!alreadyInitializedWithAnotherModel) ole.CoUninitialize()
    }
}

private val windowsAttachmentShell by lazy { Native.load("shell32", WindowsAttachmentShell::class.java) }

private interface WindowsAttachmentShell : StdCallLibrary {

    fun SHParseDisplayName(
        name: WString,
        bindingContext: Pointer?,
        item: PointerByReference,
        attributes: Int,
        actualAttributes: Pointer?,
    ): HRESULT

    fun SHOpenFolderAndSelectItems(item: Pointer, count: Int, children: Pointer?, flags: Int): HRESULT
}
