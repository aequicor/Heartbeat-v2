package io.github.aequicor.heartbeat.shell.ui.links

private val Launchers = setOf(
    "app", "appimage", "application", "bash", "bat", "bin", "cgi", "cmd", "com", "command", "cpl", "desktop",
    "dll", "dmg", "exe", "fish", "hta", "ini", "jar", "js", "jse", "lnk", "msc", "msi", "msp", "pkg", "pl",
    "ps1", "psc1", "py", "reg", "scf", "scr", "sh", "url", "vb", "vbe", "vbs", "webloc", "workflow", "wsf",
    "wsh", "zsh", "apk", "apks", "applescript", "scpt", "osax", "dylib", "so", "gadget", "rdp", "pif", "xll",
    "docm", "dotm", "xlsm", "pptm", "html", "htm", "xhtml", "svg", "svgz",
)
private val ExecutableMime = setOf(
    "application/x-msdownload", "application/vnd.microsoft.portable-executable", "application/x-mach-binary",
    "application/java-archive", "application/x-pie-executable", "application/x-executable", "application/x-desktop",
    "application/x-shellscript", "application/x-apple-diskimage", "application/vnd.android.package-archive",
    "application/x-apple-script", "application/x-ms-shortcut", "text/html", "image/svg+xml",
)

internal fun restrictedFile(name: String, mimeType: String?, prefix: ByteArray): Boolean {
    val extension = name.trimEnd(' ', '.').substringAfterLast('.', "").lowercase()
    val blocked = extension in Launchers || mimeType?.substringBefore(';')?.trim()?.lowercase() in ExecutableMime
    return blocked || name.unsafeDisplay() || executableHeader(prefix)
}

@Suppress("MagicNumber")
private fun executableHeader(prefix: ByteArray): Boolean {
    val hex = prefix.take(4).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    return hex.startsWith("4d5a") || hex.startsWith("2321") || hex in setOf(
        "7f454c46", "cffaedfe", "cefaedfe", "feedfacf", "feedface", "cafebabe", "4c000000",
    )
}
