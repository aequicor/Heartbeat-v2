package io.github.aequicor.heartbeat.features.acp.data

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CodexWindowsToolsTest {

    @Test
    fun realToolsAreAvailableBeforeStoreAliasesWithoutDisplacingExistingInstallations() = fixture { root ->
        val local = root.resolve("AppData/Local")
        val aliases = Files.createDirectories(local.resolve("Microsoft/WindowsApps"))
        val system = root.resolve("Program Files")
        val chrome = system.tool("Google/Chrome/Application", "chrome.exe")
        val edge = system.tool("Microsoft/Edge/Application", "msedge.exe")
        val runtime = root.resolve("CodexPrimaryRuntime")
        val shell = runtime.tool("dependencies/native/powershell", "pwsh.exe")
        val python = runtime.tool("dependencies/python", "python.exe")
        val env = sortedMapOf(
            String.CASE_INSENSITIVE_ORDER, "Path" to "existing;$aliases;extra",
            "LocalAppData" to "$local", "ProgramFiles" to "$system",
        )
        repeat(2) { addWindowsToolPaths(env, listOf(runtime)) }
        assertEquals("existing;$chrome;$edge;$shell;$python;$aliases;extra", env["Path"])
    }

    @Test
    fun preservesThePythonEncodingChosenByTheOperator() {
        val child = mutableMapOf("Path" to "existing")
        prepareWindowsAcpEnvironment("codex-acp", child, mapOf())
        assertEquals("1", child["PYTHONUTF8"])
        prepareWindowsAcpEnvironment("codex-acp", child, mapOf("PYTHONUTF8" to "0"))
        assertEquals("0", child["PYTHONUTF8"])
    }

    @Test
    fun packageToolsRemainAvailableAfterPrivateUserInstallations() = fixture { root ->
        val npm = root.resolve("AppData/Roaming/npm")
        val local = root.resolve("AppData/Local")
        val git = local.tool("Programs/Git/cmd", "git.exe")
        val desktop = root.resolve("Program Files/WindowsApps/Codex")
        val runtime = root.resolve("Program Files/WindowsApps/CodexPrimaryRuntime")
        val env = sortedMapOf(String.CASE_INSENSITIVE_ORDER, "Path" to npm.toString(), "LocalAppData" to "$local")
        addWindowsToolPaths(env, listOf(desktop, runtime))
        assertEquals("$npm;$git", env["Path"])
        val resources = desktop.tool("app/resources", "rg.exe")
        val fallback = runtime.tool("dependencies/native/git/cmd", "git.exe")
        repeat(2) { addWindowsToolPaths(env, listOf(desktop, runtime)) }
        assertEquals("$npm;$git;$resources;$fallback", env["Path"])
    }

    @Test
    fun systemGitIsAddedOnlyForCodexAndDoesNotOverrideExplicitPath() = fixture { root ->
        val git = root.tool("Git/cmd", "git.exe")
        val original = mapOf("ProgramFiles" to "$root", "ProgramW6432" to "$root", "Path" to "existing")
        val env = original.toMutableMap()
        prepareWindowsAcpEnvironment("codex-acp", env, mapOf())
        assertEquals("existing;$git", env["Path"])
        prepareWindowsAcpEnvironment("codex-acp", env, mapOf("PATH" to "custom"))
        assertEquals("custom", env["Path"])
        val other = original.toMutableMap()
        prepareWindowsAcpEnvironment("dsh", other, mapOf())
        assertEquals(original, other)
    }

    @Test
    fun missingRelativeOrPathSeparatingToolDirectoriesAreIgnored() = fixture { root ->
        val local = root.resolve("bad;entry")
        local.tool("Programs/Git/cmd", "git.exe")
        val env = sortedMapOf(String.CASE_INSENSITIVE_ORDER, "LOCALAPPDATA" to "$local", "ProgramFiles" to "$root")
        addWindowsToolPaths(env, listOf(Path.of("relative"), root))
        assertTrue("PATH" !in env)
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
        prepareWindowsAcpEnvironment(root.resolve("codex-acp.cmd").toString(), env, mapOf())
        assertEquals(compatible.toString(), env["JAVA_HOME"])
        assertEquals(listOf(compatible.resolve("bin").toString(), bin.toString(), "existing"), env["Path"]?.split(';'))
        assertEquals(root.resolve(".gradle").toString(), env["GRADLE_USER_HOME"])
        val home = root.resolve("heartbeat-codex-jvm")
        assertEquals("-Xmx512m \"-Duser.home=$home\"", env["JAVA_TOOL_OPTIONS"])
        assertEquals(home.resolve(".android").toString(), env["ANDROID_USER_HOME"])
        val other = original.toMutableMap()
        prepareWindowsAcpEnvironment("dsh", other, mapOf())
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

    private fun Path.tool(directory: String, name: String): Path {
        val bin = Files.createDirectories(resolve(directory))
        Files.createFile(bin.resolve(name))
        return bin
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
