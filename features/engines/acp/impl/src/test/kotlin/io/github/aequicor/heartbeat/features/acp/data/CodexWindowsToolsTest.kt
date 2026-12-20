package io.github.aequicor.heartbeat.features.acp.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodexWindowsToolsTest {

    @Test
    fun packageToolsAreAnOptionalFallbackOutsideThePrivateNpmDirectory() = fixture { root ->
        val npm = root.resolve("AppData/Roaming/npm")
        val resources = root.resolve("Program Files/WindowsApps/Codex/app/resources")
        val env = sortedMapOf(String.CASE_INSENSITIVE_ORDER, "Path" to npm.toString())
        addWindowsRipgrep(env) { null }
        addWindowsRipgrep(env) { resources }
        assertEquals(npm.toString(), env["Path"])
        Files.createDirectories(resources)
        Files.createFile(resources.resolve("rg.exe"))
        repeat(2) { addWindowsRipgrep(env) { resources } }
        assertEquals("$npm;$resources", env["Path"])
    }

    @Test
    fun usesCompatibleJavaWritableHomesAndBundledRipgrepForCodexOnly() = fixture { root ->
        val current = root.jdk("jbr-25", "25.0.2")
        val compatible = root.jdk("jbr-21", "21.0.10")
        val arch = if (System.getProperty("os.arch").equals("aarch64", true)) "arm64" else "x64"
        val target = if (arch == "arm64") "aarch64" else "x86_64"
        val bin = root.resolve("node_modules/@agentclientprotocol/codex-acp/node_modules/@openai")
            .resolve("codex-win32-$arch/vendor/$target-pc-windows-msvc/codex-path")
        Files.createDirectories(bin)
        Files.createFile(bin.resolve("rg.exe"))
        val original = mapOf(
            "JAVA_HOME" to current.toString(), "USERPROFILE" to root.toString(), "TEMP" to root.toString(),
            "Path" to "existing", "JAVA_TOOL_OPTIONS" to "-Xmx512m",
        )
        val env = original.toMutableMap()
        prepareWindowsAcpEnvironment(root.resolve("codex-acp.cmd").toString(), env, emptyMap())
        assertEquals(compatible.toString(), env["JAVA_HOME"])
        assertEquals(listOf(compatible.resolve("bin").toString(), bin.toString(), "existing"), env["Path"]?.split(';'))
        assertEquals(root.resolve(".gradle").toString(), env["GRADLE_USER_HOME"])
        val home = root.resolve("heartbeat-codex-jvm")
        assertEquals("-Xmx512m \"-Duser.home=$home\"", env["JAVA_TOOL_OPTIONS"])
        assertEquals(home.resolve(".android").toString(), env["ANDROID_USER_HOME"])
        val other = original.toMutableMap()
        prepareWindowsAcpEnvironment("dsh", other, emptyMap())
        assertEquals(original, other)
    }

    @Test
    fun honorsExplicitOverridesAndExistingJavaHomeFlags() = fixture { root ->
        val selected = root.jdk("jbr-25", "25.0.2")
        root.jdk("jbr-21", "21.0.10")
        val env = mutableMapOf("USERPROFILE" to root.toString(), "TEMP" to root.toString(), "Path" to "from-system")
        val options = mapOf(
            "java_home" to selected.toString(), "GRADLE_USER_HOME" to "custom-gradle",
            "ANDROID_USER_HOME" to "android", "JAVA_TOOL_OPTIONS" to "-Duser.home=fixed", "PATH" to "provided",
        )
        prepareWindowsAcpEnvironment("codex-acp", env, options)
        assertEquals(selected.toString(), env["java_home"])
        assertEquals("provided", env["Path"])
        assertEquals("custom-gradle", env["GRADLE_USER_HOME"])
        assertEquals("android", env["ANDROID_USER_HOME"])
        assertEquals("-Duser.home=fixed", env["JAVA_TOOL_OPTIONS"])
    }

    private fun Path.jdk(name: String, version: String): Path {
        val jdk = resolve(".jdks").resolve(name)
        Files.createDirectories(jdk.resolve("bin"))
        Files.createDirectories(jdk.resolve("conf/security"))
        for (file in listOf("bin/java.exe", "bin/javac.exe", "conf/security/java.security")) {
            Files.createFile(jdk.resolve(file))
        }
        Files.writeString(jdk.resolve("release"), "JAVA_VERSION=\"$version\"")
        return jdk
    }

    private fun fixture(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("codex tools ")
        try {
            block(root)
        } finally {
            assertTrue(root.toFile().deleteRecursively())
        }
    }
}
