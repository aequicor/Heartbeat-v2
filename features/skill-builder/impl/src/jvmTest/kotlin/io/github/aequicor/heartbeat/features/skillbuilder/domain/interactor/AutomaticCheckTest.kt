package io.github.aequicor.heartbeat.features.skillbuilder.domain.interactor

import io.github.aequicor.heartbeat.features.skillbuilder.domain.datasource.ProjectCheckCatalog.Option
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult.Artifacts
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.TaskCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutomaticCheckTest {

    private val ui = Option("ui:test", "UI", "app/ui", "test-ui")
    private val api = Option("api:test", "API", "app/api", "test-api")
    private val root = Option("test", "Корень", "", "test")
    private val all = listOf(root, api, ui)
    private val check = AutomaticCheck(all.map { it.id })

    @Test
    fun choosesMostAffectedModuleWithinFrozenCatalogue() {
        val edits = Artifacts(changedFiles = listOf("app/api/T.kt", "app/ui/A.kt", "app/ui/B.kt"))
        assertEquals(ui, check.select(all, edits))
        assertEquals(api, check.select(listOf(api), edits))
        val added = Option("new", "New", "app/ui/new", "unknown")
        assertNull(check.select(listOf(added), edits.copy(changedFiles = listOf("app/ui/new/Card.kt"))))
    }

    @Test
    fun coverageUsesDeepestFrozenModuleAndExactPathSegments() {
        val parent = "gradle:shop:jvmTest"
        val child = "gradle:shop:orders:test"
        val other = "gradle:shopper:jvmTest"
        val modules = AutomaticCheck(listOf("gradle:test", parent, child, other))
        val edits = Artifacts(changedFiles = listOf("shop/src/App.kt", "shop/orders/src/Order.kt"))
        assertFalse(modules.covers(parent, edits))
        assertFalse(modules.covers(child, edits))
        assertFalse(modules.covers("gradle:test", edits))
        assertFalse(modules.covers(parent, Artifacts(changedFiles = listOf("shopper/src/User.kt"))))
        assertTrue(modules.covers(child, Artifacts(changedFiles = listOf("shop/orders/src/Order.kt"))))
        assertTrue(modules.covers(parent, Artifacts(changedFiles = listOf("shop/src/App.kt"))))
    }

    @Test
    fun groupsCrossModuleProbesOnlyWithinTheFrozenCatalogue() {
        val ui = Option("gradle:ui:jvmTest", "UI", "ui", "./gradlew :ui:jvmTest")
        val other = Option("gradle:other:test", "Other", "other", "./gradlew :other:test")
        val unknown = Option("gradle:added:test", "Unknown", "added", "./gradlew :added:test")
        val options = listOf(ui, other, unknown, api)
        val catalogue = AutomaticCheck(listOf(ui.id, other.id, api.id))
        val original = TaskCheck("Main", "ui/src/jvmTest/kotlin/Test.kt", "text", 1, fixture = "start")
        val alternate = original.copy(click = "Open", title = "After click")
        val counter = original.copy(path = "other/src/test/kotlin/Probe.kt", counterexample = true)
        val untrusted = original.copy(path = "added/src/test/kotlin/Test.kt")
        val plan = listOf(original, alternate, counter, untrusted, original.copy(fixture = ""))
        val edited = Artifacts(changedFiles = listOf("app/api/Logic.kt"))
        assertEquals(api, catalogue.select(options, edited))
        assertEquals(
            mapOf(ui to listOf(original, alternate), other to listOf(counter)),
            catalogue.fixtures(options, edited, plan),
        )
        assertEquals(mapOf(other to listOf(counter)), catalogue.fixtures(listOf(other), edited, plan))
        for (file in listOf("gradlew", "other/build.gradle", "ui/gradle/wrapper/lib.jar", "app/api/package.json")) {
            val tampered = edited.copy(changedFiles = edited.changedFiles + file)
            assertEquals(mapOf(), catalogue.fixtures(options, tampered, plan))
        }
        assertEquals(mapOf(), catalogue.fixtures(options, edited.copy(compactOmitted = true), plan))
    }

    @Test
    fun neverRunsOnModifiedBuildFilesIncompleteEvidenceOrAnEmptyChange() {
        for (file in listOf("gradlew", "app/ui/package.json", "app/ui/build.gradle.kts", "buildSrc/Task.kt")) {
            assertNull(check.select(all, Artifacts(changedFiles = listOf(file))))
        }
        assertNull(check.select(all, Artifacts(changedFiles = listOf("App.kt"), omittedFiles = true)))
        assertNull(check.select(all, Artifacts()))
    }
}
