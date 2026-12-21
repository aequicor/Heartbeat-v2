package io.github.aequicor.heartbeat.features.skillbuilder.data.recovery

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinDef.DWORD
import com.sun.jna.platform.win32.WinNT
import java.nio.file.Path

/** Windows NIO can return a null fileKey even on NTFS. Identify the directory itself, without following links. */
internal data class WindowsDirectoryKey(
    private val volume: Long,
    private val identifier: List<Byte>,
) {

    companion object {

        fun read(path: Path): WindowsDirectoryKey? {
            val windows = Kernel32.INSTANCE
            val handle = windows.CreateFile(
                path.toString(),
                WinNT.FILE_READ_ATTRIBUTES,
                WinNT.FILE_SHARE_READ or WinNT.FILE_SHARE_WRITE or WinNT.FILE_SHARE_DELETE,
                null,
                WinNT.OPEN_EXISTING,
                WinNT.FILE_FLAG_BACKUP_SEMANTICS or WinNT.FILE_FLAG_OPEN_REPARSE_POINT,
                null,
            )
            if (handle == null || handle == WinBase.INVALID_HANDLE_VALUE) return null
            return try {
                val info = WinBase.FILE_ID_INFO()
                val ok = windows.GetFileInformationByHandleEx(
                    handle, WinBase.FileIdInfo, info.pointer, DWORD(info.size().toLong()),
                )
                if (ok) {
                    info.read()
                    WindowsDirectoryKey(info.VolumeSerialNumber, info.FileId.Identifier.map { it.toByte() })
                } else null
            } finally {
                windows.CloseHandle(handle)
            }
        }
    }
}
