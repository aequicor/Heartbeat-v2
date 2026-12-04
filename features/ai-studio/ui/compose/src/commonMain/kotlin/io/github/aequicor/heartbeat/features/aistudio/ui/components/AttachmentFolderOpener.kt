package io.github.aequicor.heartbeat.features.aistudio.ui.components

import io.github.aequicor.heartbeat.features.aistudio.presentation.chat.AiStudioScreenState.File
import kotlin.Throws as Throwable
import kotlin.coroutines.cancellation.CancellationException

/** Dispatches attachment files to the operating system. */
internal interface AttachmentFolderOpener {

    val isAvailable: Boolean

    fun canOpen(file: File): Boolean

    @Throwable(CancellationException::class)
    suspend fun open(file: File): Result<Unit>

    @Throwable(CancellationException::class)
    suspend fun reveal(originalUri: String?, managedCopyPath: String?): Result<Unit>
}

internal fun attachmentShouldReveal(name: String?, mimeType: String?): Boolean =
    name.orEmpty().trimEnd('.', ' ').substringAfterLast('.', "").lowercase() in LauncherExtensions ||
        mimeType?.substringBefore(';')?.trim()?.lowercase() in LauncherMimeTypes

private val LauncherExtensions = setOf(
    "app", "appimage", "application", "bash", "bat", "cmd", "com", "command", "cpl", "desktop", "dll", "dmg", "exe",
    "fish", "hta", "jar", "js", "jse", "lnk", "msc", "msi", "msp", "pkg", "ps1", "psc1", "py", "reg", "scf", "scr",
    "sh", "url", "vb", "vbe", "vbs", "webloc", "wsf", "wsh", "zsh",
)

private val LauncherMimeTypes = setOf(
    "application/java-archive", "application/vnd.microsoft.portable-executable", "application/x-apple-diskimage",
    "application/x-apple-script", "application/x-desktop", "application/x-executable", "application/x-mach-binary",
    "application/x-ms-shortcut", "application/x-msdos-program", "application/x-msdownload",
    "application/x-pie-executable", "application/x-shellscript", "application/x-sharedlib",
)
