package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.data.mapper.toReportPng
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource.Fixtures
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource.Observation
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.TaskCheckDataSource.Probe
import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.WorkspaceDataSource
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.containsSecrets
import io.github.aequicor.heartbeat.features.skillbuilder.domain.util.rethrowCancellation
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val MaxTestSources = 512
private const val MaxSourceBytes = 256 * 1024
private const val MaxFrameBytes = 2 * 1024 * 1024
private const val MaxCountBytes = 16
private const val MaxImageCandidates = 24
private const val MaxEntries = 512
private const val MaxDepth = 7
private const val MaxImages = 6
private const val MaxPath = 512
private val TestFile = Regex("""(?:[^/]+/)*src/(?:jvmTest|test)/kotlin/(?:[^/]+/)*[^/]+[.]kt""")
private val AllowedFile = Regex("""[\p{L}\p{N}_-][\p{L}\p{N}_. -]*""")
private val Excluded = setOf("private", "secrets", "credentials", "node_modules", "build", "vendor", "target")
private val TextFormats = setOf(
    "kt", "java", "swift", "dart", "rs", "js", "ts", "jsx", "tsx", "css", "scss", "html",
    "vue", "svelte", "xml", "py", "md", "txt", "json", "go", "sql", "sq", "yaml", "yml",
)

/** All declarations are data. The only executable fixture comes from the original project journal. */
internal class TaskCheckDataSourceImpl(
    private val ioDispatcher: CoroutineDispatcher,
    private val workspace: WorkspaceDataSource,
) : TaskCheckDataSource {

    override suspend fun fixtures(directory: String): Fixtures = withContext(ioDispatcher) {
        val project = workspace.project(directory, index = true)
        val root = Path.of(project.path)
        val candidates = project.files.asSequence().filter(::isTestPath)
            .filterNot(::containsSecrets).sorted().take(MaxTestSources)
        val previews = mutableMapOf<String, String>()
        val methods = buildMap {
            for (file in candidates) {
                currentCoroutineContext().ensureActive()
                val text = root.checkText(file) ?: continue
                val names = composeFixtures(text).filterNot(::containsSecrets)
                if (names.isEmpty()) continue
                put(file, names)
                previews[file] = composePreview(text, names)
            }
        }
        Fixtures(methods, previews)
    }

    override suspend fun count(directory: String, check: TaskCheck): Int? = withContext(ioDispatcher) {
        if (check.text.isEmpty() || check.click.isNotBlank()) return@withContext null
        val value = Path.of(directory).checkText(check.path) ?: return@withContext null
        var start = 0
        var count = 0
        while (start < value.length) {
            val next = value.indexOf(check.text, start)
            if (next < 0) break
            count++
            start = next + check.text.length
        }
        count
    }

    override suspend fun stage(directory: String, check: TaskCheck, original: String): Probe? =
        withContext(ioDispatcher) {
            val root = Path.of(directory)
            if (!isTestPath(check.path) || containsSecrets(original)) return@withContext null
            attempt {
                val parent = root.resolve(check.path).parent
                require(root.containsSafely(parent) && Files.isDirectory(parent, NOFOLLOW_LINKS))
                val name = "HeartbeatProbe" + UUID.randomUUID().toString().replace("-", "") + "Test"
                val receipt = Files.createDirectory(root.resolve(name))
                val source = composeProbe(original, name, check, receipt) ?: return@attempt null
                Files.writeString(parent.resolve("$name.kt"), source, CREATE_NEW)
                Probe(name)
            }
        }

    override suspend fun observe(directory: String, probe: Probe): Observation = withContext(ioDispatcher) {
        val root = Path.of(directory)
        val folder = root.resolve(probe.name)
        val count = root.readInside(folder.resolve("count"), MaxCountBytes)?.decodeToString()
            ?.toIntOrNull()?.takeIf { it >= 0 }
        Observation(count, root.frame(folder.resolve("screen.png")))
    }

    override suspend fun stagePreview(
        directory: String,
        target: ProjectCheckCatalog.Option,
        changedFiles: List<String>,
    ): Probe? = withContext(ioDispatcher) {
        val root = Path.of(directory)
        val scope = target.scope.takeIf { it.isNotBlank() }?.plus("/").orEmpty()
        val sourceSet = if (target.id.endsWith(":jvmTest")) "jvmTest" else "test"
        val folder = root.resolve("${scope}src/$sourceSet/kotlin")
        val name = "HeartbeatProbe" + UUID.randomUUID().toString().replace("-", "") + "Test"
        val receipt = root.resolve(name)
        val source = changedFiles.asSequence()
            .filter { it.startsWith("${scope}src/") && it.endsWith(".kt") }
            .filter { it.removePrefix("${scope}src/").substringBefore('/') in MainSourceSets }
            .sortedByDescending { it.endsWith("Demo.kt") }
            .mapNotNull { root.checkText(it) }
            .firstNotNullOfOrNull { composeScreenshot(it, name, receipt) } ?: return@withContext null
        attempt {
            var parent = root
            for (part in root.relativize(folder)) {
                parent = parent.resolve(part)
                if (Files.notExists(parent, NOFOLLOW_LINKS)) Files.createDirectory(parent)
                require(Files.isDirectory(parent, NOFOLLOW_LINKS) && root.containsSafely(parent))
            }
            Files.createDirectory(receipt)
            Files.writeString(folder.resolve("$name.kt"), source, CREATE_NEW)
            Probe(name)
        }
    }

    override suspend fun screenshots(directory: String, target: ProjectCheckCatalog.Option): List<String> =
        withContext(ioDispatcher) {
            val root = Path.of(directory)
            val module = root.resolve(target.scope)
            val pictures = mutableListOf<String>()
            val folders = listOf("build/screenshots", "build/reports/tests", "build/outputs/screenshots")
            for (name in folders) {
                val folder = module.resolve(name)
                val candidates = attempt { root.candidates(folder) }.orEmpty()
                for (candidate in candidates) {
                    currentCoroutineContext().ensureActive()
                    if (pictures.size == MaxImages) return@withContext pictures
                    root.frame(candidate)?.let { if (it !in pictures) pictures.add(it) }
                }
            }
            pictures
        }
}

private val MainSourceSets = setOf("main", "commonMain", "jvmMain")

internal fun isTestPath(path: String): Boolean = safeName(path) && TestFile.matches(path)

internal fun Path.checkText(name: String): String? {
    if (!safeName(name) || name.substringAfterLast('.').lowercase() !in TextFormats) return null
    val bytes = readInside(resolve(name), MaxSourceBytes)
    return attempt { bytes?.decodeToString(throwOnInvalidSequence = true) }
        ?.takeUnless { '\u0000' in it || containsSecrets(it) }
}

private fun safeName(name: String): Boolean =
    name.length in 1..MaxPath && name.split('/').all { AllowedFile.matches(it) && it.lowercase() !in Excluded }

private fun Path.candidates(folder: Path): List<Path> {
    if (!Files.isDirectory(folder, NOFOLLOW_LINKS) || !containsSafely(folder)) return listOf()
    return Files.walk(folder, MaxDepth).use { paths ->
        paths.iterator().asSequence().take(MaxEntries)
            .filter { Files.isRegularFile(it, NOFOLLOW_LINKS) && it.fileName.toString().endsWith(".png", true) }
            .take(MaxImageCandidates).sorted().toList()
    }
}

private fun Path.frame(file: Path): String? = attempt {
    val bytes = readInside(file, MaxFrameBytes) ?: return@attempt null
    require(bytes.size >= PngSignature.size && bytes.copyOf(PngSignature.size).contentEquals(PngSignature))
    bytes.toReportPng().takeIf { it.length <= MaxFrameBytes * 2 }
}

private val PngSignature = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

private fun Path.containsSafely(child: Path): Boolean =
    child.startsWith(this) && child.normalize() == child && child.toRealPath() == child

private fun Path.readInside(file: Path, limit: Int): ByteArray? = attempt {
    require(Files.isRegularFile(file, NOFOLLOW_LINKS) && containsSafely(file))
    require(Files.size(file) <= limit)
    Files.newInputStream(file, NOFOLLOW_LINKS).use { stream ->
        stream.readNBytes(limit + 1).takeIf { it.size <= limit }
    }
}

// An absent, malformed or unreadable observation is not a successful assertion.
private inline fun <T> attempt(block: () -> T): T? =
    runCatching(block).rethrowCancellation().getOrNull()
