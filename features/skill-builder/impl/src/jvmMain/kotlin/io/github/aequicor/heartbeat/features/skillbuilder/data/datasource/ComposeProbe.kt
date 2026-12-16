package io.github.aequicor.heartbeat.features.skillbuilder.data.datasource

import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import java.nio.file.Path
import java.util.Base64

private const val MaxMethodsPerSource = 64
private const val MaxPreview = 2600
private const val MaxSharedSetup = 1100
private const val MaxMethodSetup = 520
private const val PreviewMethods = 5
private val VisibleLabel = Regex("""on(?:All)?Nodes?WithText\("([^"\n$]{1,100})"(?=[,)])""")
private val Package = Regex("""(?m)^package[ \t]+[\w.]+[ \t]*$""")
private val TestClass = Regex("""(?m)^(?:(?:internal|public) +)?class +([A-Za-z_]\w*) *\{[ \t]*$""")
private val FirstTest = Regex("""(?m)^[ \t]+@Test\b""")
private val ComposeTest = Regex(
    """(?m)^[ \t]+@Test\s+fun\s+([A-Za-z_]\w*)\s*\(\s*\)\s*=\s*""" +
        """run(?:Desktop)?ComposeUiTest\s*(?:\([0-9, \t\n]*\)\s*)?\{""",
)
private val Mount = Regex("""(?m)^([ \t]+)setContent[ \t]*\{[^\n]*""")
private val ProbeName = Regex("HeartbeatProbe[a-f0-9]{32}Test")
private val Demo = Regex(
    """(?m)^@Composable\s+(?:@Preview(?:\([^\r\n]*\))?\s+)?(?:public\s+|internal\s+)?""" +
        """fun\s+([A-Za-z_]\w*(?:Demo|Screen|Preview))\s*\(\s*\)""",
)
private val Imports = listOf(
    "androidx.compose.ui.test.*",
    "androidx.compose.ui.graphics.asSkiaBitmap",
).joinToString("\n") { "import $it" }

/**
 * Replay the initialization of a pre-existing, independently frozen Compose test, not its assertions.
 * Only a plain named test on a single class with an explicit setContent block is supported.
 * Model-provided text and click labels are encoded as data. Expected values stay outside the test process.
 */
internal fun composeProbe(source: String, name: String, check: TaskCheck, output: Path): String? {
    require(ProbeName.matches(name))
    val text = source.replace("\r\n", "\n")
    val header = fixtureHeader(text, name)
    val setup = fixtureSetup(text, check.fixture)
    if (header == null || setup == null) return null
    return buildString {
        append(header)
        appendLine(setup)
        appendLine("        waitForIdle()")
        appendLine("        run heartbeatCheck@{")
        if (check.click.isNotBlank()) appendLine(clickAction(check.click))
        appendLine(observation(check.text, output))
        appendLine("        }")
        appendLine("    }")
        appendLine("}")
    }
}

/** Keep discovery and replay on the same parser. Unsupported and ambiguous mounts are not candidates. */
internal fun composeFixtures(source: String): List<String> {
    val text = source.replace("\r\n", "\n")
    if (fixtureHeader(text, "Probe") == null) return emptyList()
    val matches = ComposeTest.findAll(text).take(MaxMethodsPerSource).toList()
    val unique = matches.groupingBy { it.groupValues[1] }.eachCount()
    return matches.mapNotNull { test ->
        val method = test.groupValues[1]
        val end = FirstTest.find(text, test.range.last + 1)?.range?.first ?: text.length
        method.takeIf { unique[it] == 1 && mounted(text.substring(test.range.first, end)) != null }
    }
}

/** A failed shell read must not force the planner to guess what a mounted test actually displays. */
internal fun composePreview(source: String, methods: List<String>): String {
    val text = source.replace("\r\n", "\n")
    val header = TestClass.find(text) ?: return ""
    val first = FirstTest.find(text) ?: return ""
    val shared = text.substring(header.range.last + 1, first.range.first)
    return buildString {
        appendLine(shared.compact(MaxSharedSetup))
        for (test in ComposeTest.findAll(text)) {
            if (test.groupValues[1] !in methods.take(PreviewMethods)) continue
            val end = FirstTest.find(text, test.range.last + 1)?.range?.first ?: text.length
            val body = text.substring(test.range.first, end)
            val setup = mounted(body) ?: continue
            appendLine(setup.compact(MaxMethodSetup))
            val selectors = VisibleLabel.findAll(body, setup.length).map { it.groupValues[1] }.distinct().take(6)
            appendLine(selectors.joinToString(" | "))
        }
    }.take(MaxPreview)
}

private fun String.compact(limit: Int): String = lineSequence().map { it.trim() }
    .filter { it.isNotEmpty() && !it.startsWith("//") }.joinToString(" ").take(limit)

private fun fixtureHeader(source: String, name: String): String? {
    val pkg = Package.find(source)?.value
    val klass = TestClass.findAll(source).singleOrNull()?.groups?.get(1)
    val start = FirstTest.find(source)?.range?.first ?: 0
    if (klass == null || pkg == null || klass.range.last >= start) return null
    return source.substring(0, start).replaceRange(klass.range, name).replaceFirst(pkg, "$pkg\n\n$Imports")
}

private fun fixtureSetup(source: String, fixture: String): String? {
    val test = ComposeTest.findAll(source).singleOrNull { it.groupValues[1] == fixture } ?: return null
    val end = FirstTest.find(source, test.range.last + 1)?.range?.first ?: source.length
    return mounted(source.substring(test.range.first, end))
}

private fun mounted(body: String): String? {
    val mount = Mount.find(body) ?: return null
    val start = mount.range.last + 1
    val finish = if (mount.value.trimEnd().endsWith('}')) {
        start
    } else {
        val close = Regex("(?m)^" + Regex.escape(mount.groupValues[1]) + "[}][ \\t]*$")
        close.find(body, start)?.range?.last?.plus(1)
    }
    return finish?.let { body.substring(0, it) }
}

// Base64 leaves no interpolation, quotes or line endings from outside the trusted source.
private fun literal(text: String): String {
    val data = Base64.getEncoder().encodeToString(text.toByteArray())
    return "java.util.Base64.getDecoder().decode(\"$data\").decodeToString()"
}

private fun clickAction(label: String): String = """
        val hbCandidates = onAllNodes(hasText(${literal(label)}) and hasClickAction() and isEnabled())
        val hbActions = hbCandidates.fetchSemanticsNodes()
        val hbButton = hbActions.indices.singleOrNull {
            val box = hbActions[it].boundsInRoot
            box.width > 0f && box.height > 0f
        } ?: return@heartbeatCheck
        hbCandidates[hbButton].performClick()
        waitForIdle()
""".trimEnd()

/** Only a package and a parameterless public or internal Compose entry point enter the generated test. */
internal fun composeScreenshot(source: String, name: String, output: Path): String? {
    require(ProbeName.matches(name))
    val text = source.replace("\r\n", "\n")
    val pkg = Package.find(text)?.value ?: return null
    val entry = Demo.find(text)?.groupValues?.get(1) ?: return null
    return """
$pkg

$Imports
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class $name {
    @Test
    fun render() = runComposeUiTest {
        setContent { $entry() }
        waitForIdle()
${captureFrame(output)}
    }
}
""".trim()
}

private fun observation(text: String, output: Path): String = """
        val hbFolder = java.nio.file.Paths.get(${literal(output.toString())})
        val hbLabel = ${literal(text)}
        val hbCount = onAllNodesWithText(hbLabel, substring = true, useUnmergedTree = true)
            .fetchSemanticsNodes().count { it.boundsInRoot.width > 0f && it.boundsInRoot.height > 0f }
        val hbNew = java.nio.file.StandardOpenOption.CREATE_NEW
        java.nio.file.Files.writeString(hbFolder.resolve("count"), hbCount.toString(), hbNew)
${captureFrame(output)}
""".trimEnd()

private fun captureFrame(output: Path): String = """
        val hbImages = java.nio.file.Paths.get(${literal(output.toString())})
        val hbRoots = onAllNodes(isRoot(), useUnmergedTree = true)
        val hbNodes = hbRoots.fetchSemanticsNodes()
        val hbIndex = hbNodes.indices.lastOrNull { hbNodes[it].boundsInRoot.width > 0f }
        if (hbIndex != null) {
            val hbShot = hbRoots[hbIndex].captureToImage()
            val hbPng = org.jetbrains.skia.Image.makeFromBitmap(hbShot.asSkiaBitmap()).use { image ->
                image.encodeToData()?.use { it.bytes }
            }
            if (hbPng != null) java.nio.file.Files.write(hbImages.resolve("screen.png"), hbPng,
                java.nio.file.StandardOpenOption.CREATE_NEW)
        }
""".trimEnd()
