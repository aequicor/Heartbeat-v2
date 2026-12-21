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
    val temp = absoluteDirectory(env["TEMP"]) ?: absoluteDirectory(env["TMP"])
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
        if ("LOCALAPPDATA" in env) addWindowsRipgrep(env) { CodexPackageTools.directory }
    }
    // In a Windows sandbox Java can resolve user.home to the drive root. Gradle, Android and
    // Skiko then try to create C:\.gradle, C:\.android and C:\.skiko.
    if (user != null) env.putIfAbsent("GRADLE_USER_HOME", user.resolve(".gradle").toString())
    if (temp != null && "JAVA_TOOL_OPTIONS" !in pinned) configureJavaHome(env, temp)
    environment.putAll(env)
}

private fun configureJavaHome(env: MutableMap<String, String>, temp: Path) {
    val options = listOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS").mapNotNull { env[it] }
    if (options.any { "-Duser.home=" in it }) return
    val home = temp.resolve("heartbeat-codex-jvm")
    val flag = "\"-Duser.home=$home\""
    env["JAVA_TOOL_OPTIONS"] = listOfNotNull(env["JAVA_TOOL_OPTIONS"], flag).joinToString(" ")
    env.putIfAbsent("ANDROID_USER_HOME", home.resolve(".android").toString())
}

private fun absoluteDirectory(value: String?): Path? = try {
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
