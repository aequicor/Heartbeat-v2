package io.github.aequicor.heartbeat.features.acp.data

import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** Only the child process receives these defaults. Explicit ACP settings always take precedence. */
internal fun configureCodexTools(
    executable: String,
    environment: MutableMap<String, String>,
    overrides: Map<String, String>,
) {
    val env = environment.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    val pinned = overrides.keys.toSortedSet(String.CASE_INSENSITIVE_ORDER)
    val user = absoluteDirectory(env["USERPROFILE"])
    val inheritedJava = absoluteDirectory(env["JAVA_HOME"])
    val java = if ("JAVA_HOME" in pinned) inheritedJava else compatibleJdk(inheritedJava, user)
    if (java != null && "JAVA_HOME" !in pinned) env["JAVA_HOME"] = java.toString()
    if ("PATH" !in pinned) {
        val directories = mutableListOf<String>()
        if (java != null && java != inheritedJava) directories.add(java.resolve("bin").toString())
        val bundled = bundledRipgrep(executable)
        if (bundled != null) directories.add(bundled.toString())
        val path = directories + listOfNotNull(env["PATH"])
        if (path.isNotEmpty()) env["PATH"] = path.joinToString(";")
        val packages = if ("LOCALAPPDATA" in env) CodexPackageTools.directories() else listOf()
        addWindowsToolPaths(env, packages)
        // Keep non-ASCII project instructions intact when Python writes to a pipe.
        env.putIfAbsent("PYTHONUTF8", "1")
    }
    // In a Windows sandbox Java can resolve user.home to the drive root. Gradle, Android and
    // Skiko then try to create C:\.gradle, C:\.android and C:\.skiko.
    if (user != null) configureCodexGradle(env, pinned, user)
    val temp = absoluteDirectory(env["TEMP"]) ?: absoluteDirectory(env["TMP"])
    if (temp != null && "JAVA_TOOL_OPTIONS" !in pinned) configureJavaHome(env, temp)
    environment.putAll(env)
}

// A tool visible under AppData to Heartbeat may be unavailable to the Windows sandbox.
// Prefer inherited installations, but resolve real binaries before Windows Store execution aliases.
internal fun addWindowsToolPaths(environment: MutableMap<String, String>, packages: List<Path>) {
    val path = environment["PATH"].orEmpty()
    val known = path.split(';').map { it.trim('"') }.toSortedSet(String.CASE_INSENSITIVE_ORDER)
    val directories = mutableListOf<String>()
    fun include(directory: Path, executable: String) {
        val name = directory.toString()
        if (!directory.isAbsolute || ';' in name) return
        if (Files.isRegularFile(directory.resolve(executable)) && known.add(name)) {
            directories.add(name)
        }
    }
    val local = absoluteDirectory(environment["LOCALAPPDATA"])
    if (local != null) {
        include(local.resolve("Programs/Git/cmd"), "git.exe")
        include(local.resolve("Microsoft/WinGet/Links"), "rg.exe")
        include(local.resolve("Google/Chrome/Application"), "chrome.exe")
        include(local.resolve("Microsoft/Edge/Application"), "msedge.exe")
    }
    for (key in listOf("ProgramFiles", "ProgramW6432", "ProgramFiles(x86)")) {
        val system = absoluteDirectory(environment[key]) ?: continue
        include(system.resolve("Git/cmd"), "git.exe")
        include(system.resolve("PowerShell/7"), "pwsh.exe")
        include(system.resolve("Google/Chrome/Application"), "chrome.exe")
        include(system.resolve("Microsoft/Edge/Application"), "msedge.exe")
    }
    for (root in packages) {
        include(root.resolve("app/resources"), "rg.exe")
        include(root.resolve("dependencies/native/git/cmd"), "git.exe")
        include(root.resolve("dependencies/native/powershell"), "pwsh.exe")
        include(root.resolve("dependencies/python"), "python.exe")
    }
    if (directories.isNotEmpty()) {
        val entries = if (path.isBlank()) mutableListOf() else path.split(';').toMutableList()
        val aliases = local?.resolve("Microsoft/WindowsApps")?.toString()
        val index = entries.indexOfFirst { it.trim('"').trimEnd('\\', '/').equals(aliases, ignoreCase = true) }
        entries.addAll(if (index < 0) entries.size else index, directories)
        environment["PATH"] = entries.joinToString(";")
    }
}

private fun configureJavaHome(env: MutableMap<String, String>, temp: Path) {
    val options = listOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS").mapNotNull { env[it] }
    if (options.any { "-Duser.home=" in it }) return
    val home = temp.resolve("heartbeat-codex-jvm")
    val flag = "\"-Duser.home=$home\""
    env["JAVA_TOOL_OPTIONS"] = listOfNotNull(env["JAVA_TOOL_OPTIONS"], flag).joinToString(" ")
    env.putIfAbsent("ANDROID_USER_HOME", home.resolve(".android").toString())
}

internal fun absoluteDirectory(value: String?): Path? = try {
    value?.let { Path.of(it.trim('"')) }?.takeIf { it.isAbsolute && Files.isDirectory(it) }
} catch (_: InvalidPathException) {
    null
}

private fun Path.isJdk(): Boolean =
    Files.isRegularFile(resolve("bin/java.exe")) && Files.isRegularFile(resolve("bin/javac.exe")) &&
        Files.isRegularFile(resolve("conf/security/java.security"))

private fun Path.javaVersion(): Int? = try {
    Files.newBufferedReader(resolve("release")).useLines { lines ->
        lines.firstOrNull { it.startsWith("JAVA_VERSION=") }?.substringAfter('=')?.trim('"')
            ?.substringBefore('.')?.substringBefore('-')?.toIntOrNull()
    }
} catch (_: IOException) {
    null
}

private const val RestrictedJdk = 25
private const val FallbackJdk = 21

private fun compatibleJdk(inherited: Path?, user: Path?): Path? {
    // JDK 25 can fail to load java.security under the Windows restricted token. Prefer an installed
    // JDK 21 in that case. Keep other working toolchains and never change the machine's Java setup.
    val usable = inherited != null && inherited.isJdk() && inherited.javaVersion() != RestrictedJdk
    if (usable || user == null) return inherited
    val jdks = user.resolve(".jdks")
    return try {
        Files.newDirectoryStream(jdks).use { directories ->
            directories.filter { it.isJdk() && it.javaVersion() == FallbackJdk }
                .minByOrNull { it.fileName.toString() }
        } ?: inherited
    } catch (_: IOException) {
        inherited
    }
}

private fun bundledRipgrep(executable: String): Path? {
    val adapter = Path.of(executable)
    if (!adapter.isAbsolute) return null
    val vendor = adapter.parent.resolve("node_modules/@agentclientprotocol/codex-acp/node_modules/@openai")
    val arm = System.getProperty("os.arch").equals("aarch64", ignoreCase = true)
    val arch = if (arm) "arm64" else "x64"
    val target = if (arm) "aarch64" else "x86_64"
    val dir = vendor.resolve("codex-win32-$arch/vendor/$target-pc-windows-msvc/codex-path")
    return dir.takeIf { Files.isRegularFile(it.resolve("rg.exe")) }
}
