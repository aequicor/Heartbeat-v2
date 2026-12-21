package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MaxManifestBytes = 128 * 1024
private const val MaxManifests = 128
private const val MaxEntries = 8_192
private const val MaxDepth = 12
private val Segment = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,79}")
private val SkipDirectories = setOf(
    "build", "buildsrc", "node_modules", "vendor", "dist", "target", "out", "cache", "coverage",
    "private", "secrets", "credentials", "generated", "src",
)
private val Wrapper = if (File.separatorChar == '\\') "gradlew.bat" else "gradlew"
private val GradleManifests = listOf("build.gradle.kts", "build.gradle")
private val GradleSettings = listOf("settings.gradle.kts", "settings.gradle")
private val Includes = Regex("""(?m)^[ \t]*include[ \t]*(?:\(([^)]*)\)|([^\r\n]+))""")
private val IncludedName = Regex("""["']:?[A-Za-z0-9_.:-]+["']""")
private val HeartbeatJvm = Regex("""\bheartbeat-kmp-(?:api|universal|compose|decompose)\b""")
private val Multiplatform = Regex("""\b(?:multiplatform|kmp|kotlinMultiplatform)\b""")
private val JvmTarget = Regex("""\bjvm\s*(?:\(\s*\)|\{)""")
private val JvmPlugin = Regex(
    """\bkotlin(?:\.jvm\b|\s*\(\s*["']jvm["']\s*\))|""" +
        """(?:^|[\s"'`(])(?:java(?:-library)?|application)(?=$|[\s"'`;)])""",
)
private val Plugins = Regex("""\bplugins\s*\{([^}]*)}""")
private val NotApplied = Regex("""\bapply\s+false\b""")
private val PackageManagers = listOf("npm", "pnpm", "yarn")

internal fun isPackageManager(command: String): Boolean = command.lowercase() in PackageManagers

private val Scripts = mapOf("test" to "Тесты", "build" to "Сборка", "lint" to "Проверка кода")

/** Read manifests only. Project-defined script bodies and dynamically computed Gradle paths never become arguments. */
internal class ProjectCheckCatalogImpl(
    private val ioDispatcher: CoroutineDispatcher,
) : ProjectCheckCatalog {

    override suspend fun discover(root: String): List<Option> = withContext(ioDispatcher) {
        try {
            val directory = Path.of(root)
            val absolute = directory.isAbsolute && directory == directory.normalize()
            if (!absolute || !Files.isDirectory(directory, NOFOLLOW_LINKS)) return@withContext listOf()
            catalog(directory.toRealPath())
        } catch (_: InvalidPathException) {
            listOf()
        } catch (_: IOException) {
            listOf()
        } catch (_: SecurityException) {
            listOf()
        }
    }

    private suspend fun catalog(root: Path): List<Option> {
        val scopes = if (Files.isRegularFile(root.resolve(Wrapper), NOFOLLOW_LINKS)) root.modules() + "" else setOf()
        val manifests = root.manifests()
        val entries = mutableListOf<Option>()
        val defaultManager = root.packageManager(root.packageData())
        for (file in manifests.sorted()) {
            currentCoroutineContext().ensureActive()
            val scope = root.relativize(file.parent).joinToString("/")
            val option = when {
                file.fileName.toString() == "package.json" -> file.parent.nodeOption(scope, defaultManager)
                scope in scopes -> file.gradleOption(scope)
                else -> null
            }
            if (option != null) entries.add(option)
        }
        return entries.distinctBy { it.scope }.sortedBy { it.scope }
    }
}

private suspend fun Path.manifests(): List<Path> {
    val context = currentCoroutineContext()
    val found = mutableListOf<Path>()
    var visited = 0
    Files.walkFileTree(this, setOf(), MaxDepth, object : SimpleFileVisitor<Path>() {

        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            context.ensureActive()
            val name = dir.fileName?.toString().orEmpty()
            return when {
                ++visited > MaxEntries -> FileVisitResult.TERMINATE
                dir == this@manifests -> FileVisitResult.CONTINUE
                !Segment.matches(name) || name.lowercase() in SkipDirectories || containsSecrets(name) ->
                    FileVisitResult.SKIP_SUBTREE
                else -> FileVisitResult.CONTINUE
            }
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            context.ensureActive()
            if (++visited > MaxEntries || found.size >= MaxManifests) return FileVisitResult.TERMINATE
            val name = file.fileName.toString()
            if (attrs.isRegularFile && (name in GradleManifests || name == "package.json")) found.add(file)
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
            if (++visited > MaxEntries) FileVisitResult.TERMINATE else FileVisitResult.CONTINUE
    })
    return found
}

private fun Path.manifestText(): String? = try {
    if (!Files.isRegularFile(this, NOFOLLOW_LINKS) || toRealPath() != this) null else {
        Files.newInputStream(this, NOFOLLOW_LINKS).use { it.readNBytes(MaxManifestBytes + 1) }
            .takeIf { it.size in 1..MaxManifestBytes }?.decodeToString()?.removePrefix("\uFEFF")
    }
} catch (_: IOException) {
    null
}

private fun Path.modules(): Set<String> {
    val settings = GradleSettings.firstNotNullOfOrNull { resolve(it).manifestText() } ?: return setOf()
    val code = settings.lineSequence().joinToString("\n") { it.substringBefore("//") }
    return Includes.findAll(code)
        .flatMap { match -> (match.groupValues[1] + match.groupValues[2]).split(',') }
        .map(String::trim)
        .filter(IncludedName::matches)
        .map { it.drop(1).dropLast(1).removePrefix(":").replace(':', '/') }
        .toSet()
}

private fun Path.gradleOption(scope: String): Option? {
    val source = manifestText().orEmpty().lineSequence().joinToString("\n") { it.substringBefore("//") }
    val plugins = Plugins.find(source)?.groupValues?.get(1).orEmpty()
        .lineSequence().filterNot(NotApplied::containsMatchIn).joinToString("\n")
    val task = when {
        HeartbeatJvm.containsMatchIn(plugins) -> "jvmTest"
        Multiplatform.containsMatchIn(plugins) && JvmTarget.containsMatchIn(source) -> "jvmTest"
        JvmPlugin.containsMatchIn(plugins) -> "test"
        else -> return null
    }
    val target = if (scope.isEmpty()) ":$task" else ":${scope.replace('/', ':')}:$task"
    return Option("gradle$target", targetName(scope, "Тесты"), scope, "./$Wrapper $target")
}

private fun Path.packageData(): JsonObject? = try {
    resolve("package.json").manifestText()?.let { Json.parseToJsonElement(it) as? JsonObject }
} catch (_: SerializationException) {
    null
}

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

private fun Path.packageManager(data: JsonObject?, inherited: String? = "npm"): String? {
    val declared = data?.string("packageManager")?.substringBefore('@')
    if (declared != null) return PackageManagers.firstOrNull { it == declared }
    return when {
        Files.isRegularFile(resolve("pnpm-lock.yaml"), NOFOLLOW_LINKS) -> "pnpm"
        Files.isRegularFile(resolve("yarn.lock"), NOFOLLOW_LINKS) -> "yarn"
        Files.isRegularFile(resolve("package-lock.json"), NOFOLLOW_LINKS) -> "npm"
        else -> inherited
    }
}

private fun Path.nodeOption(scope: String, defaultManager: String?): Option? {
    val data = packageData()
    val script = data?.scriptName()
    val manager = packageManager(data, defaultManager)
    if (script == null || manager == null) return null
    val flag = when (manager) {
        "pnpm" -> "--dir"
        "yarn" -> "--cwd"
        else -> "--prefix"
    }
    val option = if (scope.isBlank()) "" else " $flag $scope"
    val id = if (scope.isEmpty()) "$manager:$script" else "$manager:${scope.replace('/', ':')}:$script"
    return Option(id, targetName(scope, Scripts.getValue(script)), scope, "$manager$option run $script")
}

private fun JsonObject.scriptName(): String? {
    val scripts = get("scripts") as? JsonObject ?: return null
    return Scripts.keys.firstOrNull { name ->
        val body = scripts.string(name)
        body != null && "no test specified" !in body
    }
}

private fun targetName(scope: String, title: String): String = when {
    scope.isEmpty() -> "$title проекта"
    scope == "platform/desktop" -> "$title настольного приложения"
    scope.endsWith("/ui/compose") -> "$title интерфейса · ${scope.removeSuffix("/ui/compose")}"
    else -> "$title · $scope"
}
