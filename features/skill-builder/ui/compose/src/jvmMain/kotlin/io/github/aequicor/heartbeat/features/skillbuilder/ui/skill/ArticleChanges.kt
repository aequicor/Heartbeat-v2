package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionResult
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.ExecutionSnapshot
import io.github.aequicor.heartbeat.features.skillbuilder.domain.model.Hypothesis
import kotlinx.coroutines.launch
import ru.aequicor.uikit.workspace.AuthoringLayout as Tokens
import ru.aequicor.uikit.workspace.WorkspaceLayout as Layout

@Composable
internal fun ArticleTitle(text: String, modifier: Modifier = Modifier) {
    val authoringInk = Tokens.current
    SkillText(text, modifier.fillMaxWidth().background(authoringInk.Canvas).semantics { heading() }
        .padding(vertical = Layout.ContentInset), bold = true, size = 24)
}

@Composable
private fun ChangesTitle(scroll: LazyListState, start: Int, index: Int, file: String = "") {
    val authoringInk = Tokens.current
    val scope = rememberCoroutineScope()
    fun center(target: Int) {
        scope.launch { scroll.scrollToItem(target, -scroll.layoutInfo.viewportSize.height / 2) }
    }
    Column(Modifier.fillMaxWidth().background(authoringInk.Canvas)) {
        ArticleTitle("Изменения", Modifier.clickable { center(start) })
        if (file.isNotEmpty()) {
            SkillText(file, Modifier.fillMaxWidth().background(authoringInk.ControlSurface)
                .clickable { center(index) }.padding(Layout.ChromeInset), bold = true)
        }
    }
}

internal fun LazyListScope.articleChanges(
    result: ExecutionResult,
    files: List<DiffFile>,
    changes: ImplementationDiff,
    scroll: LazyListState,
) {
    val artifacts = result.artifacts
    // Matrix, report title and article occupy the first three slots.
    val start = 3
    if (files.isEmpty()) stickyHeader { index -> ChangesTitle(scroll, index, index) }
    files.forEachIndexed { number, file ->
        stickyHeader(key = "path-${result.id}-$number") { index ->
            ChangesTitle(scroll, start, index, file.title)
        }
        val mode = if (file.known) DiffFile.Mode.Unified else DiffFile.Mode.After
        file.hint(mode)?.let { item { DiffHint(it) } }
        items(file.lines) { line -> DiffRow(file, line, mode) {} }
    }
    if (changes.files.isEmpty() && !changes.empty) changes.appendTo(this)
    item {
        if (artifacts == null) SkillText("Файлы этого повтора не сохранены.")
        else {
            if (files.isEmpty() && changes.empty) SkillText("Нет сохранённых изменений.")
            if (artifacts.omittedFiles) SkillText("Часть файлов не сохранена.")
            (artifacts.missing + changes.unlisted).distinct().forEach { SkillText(it) }
        }
    }
}

@Composable
internal fun rememberArticleFiles(
    snapshot: ExecutionSnapshot?,
    result: ExecutionResult?,
    hypothesis: Hypothesis?,
    changes: ImplementationDiff,
): List<DiffFile> = remember(snapshot?.id, result, hypothesis, changes) {
    val before = result?.artifacts?.configurationBefore.orEmpty()
    buildList {
        if (hypothesis != null && snapshot != null) {
            val changed = hypothesis.prompt.isNotBlank() && hypothesis.prompt != snapshot.inputs.prompt
            if (snapshot.usesVariantPrompt && changed) {
                add(DiffFile("Исходный промпт", snapshot.inputs.prompt, hypothesis.prompt))
            }
            hypothesis.files.forEach { (path, text) ->
                if (path !in before || before[path] != text) add(DiffFile(path, before[path], text, path in before))
            }
        }
        addAll(changes.files)
    }
}
