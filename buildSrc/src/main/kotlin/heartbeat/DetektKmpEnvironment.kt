package heartbeat

import org.gradle.api.artifacts.transform.CacheableTransform
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.process.ExecOperations
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.inject.Inject

/** Detekt #9602. Build the analysis environment from the pinned source with separate KMP modules. */
@CacheableTransform
abstract class DetektKmpEnvironment : TransformAction<DetektKmpEnvironment.Parameters> {
    interface Parameters : TransformParameters {
        @get:Classpath
        val cli: ConfigurableFileCollection
    }

    @get:InputArtifact
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sources: Provider<FileSystemLocation>

    @get:Inject
    abstract val exec: ExecOperations

    override fun transform(outputs: TransformOutputs) {
        val source = Files.createTempDirectory("detekt-kmp-").resolve("EnvironmentAware.kt")
        try {
            Files.writeString(source, environmentSource())
            val output = outputs.file("detekt-kmp-environment.jar")
            // Use Detekt's own Kotlin compiler and Analysis API, which can differ from the app's.
            exec.javaexec {
                classpath = parameters.cli
                mainClass.set("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler")
                args("-no-stdlib", "-no-reflect", "-cp", parameters.cli.asPath, "-d", output.absolutePath, source)
            }
        } finally {
            Files.deleteIfExists(source)
            Files.deleteIfExists(source.parent)
        }
    }

    private fun environmentSource(): String {
        val archive = sources.get().asFile
        val bytes = ZipFile(archive).use { zip ->
            zip.getInputStream(checkNotNull(zip.getEntry(EnvironmentPath))).use { it.readBytes() }
        }
        check(MessageDigest.getInstance("SHA-256").digest(bytes).toHexString() == SourceDigest) {
            "Review Detekt #9602 before adapting the new analysis environment in ${archive.name}."
        }
        val source = bytes.decodeToString()
        return source.replaceRange(
            source.indexOf("sourceModule = buildKtSourceModule"),
            source.indexOf("addModule(sourceModule)") + "addModule(sourceModule)".length,
            SourceModules,
        ).replace("sourceModule: KaSourceModule", "sourceModules: List<KaSourceModule>")
            .replace("sourceModule.psiRoots", "sourceModules.flatMap { it.psiRoots }")
    }
}

private const val EnvironmentPath = "dev/detekt/core/settings/EnvironmentAware.kt"
private const val SourceDigest = "b1b8d1fb32f1e26665ba67700e70e32369d29b7cccb126f7a9fb9312dcae05bc"

// Both analysis tasks have JVM binaries on the classpath. Keep that platform for Java interop
// and express the dependency of the platform implementation on its common declarations explicitly.
private val SourceModules = """
    val (shared, specific) = configuration.kotlinSourceRoots.map { Path(it.path) }
        .partition { "/src/commonMain/" in it.toString().replace('\\', '/') }

    fun module(name: String, roots: List<java.nio.file.Path>, common: KaSourceModule? = null) =
        buildKtSourceModule {
            addSourceRoots(roots)
            moduleName = name
            platform = targetPlatform
            common?.let { addDependsOnDependency(it) }
            jdk?.let { addRegularDependency(it) }
            friends?.let {
                addFriendDependency(it)
                addRegularDependency(it)
            }
            addRegularDependency(dependencies)
            languageVersionSettings = configuration.languageVersionSettings
        }

    val common = module("commonMain", shared)
    val target = module("platform", specific, common)
    addModule(common)
    addModule(target)
    sourceModules = listOf(common, target)
""".trimIndent()
