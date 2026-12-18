package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DiffInlineTest {

    @Test
    fun highlightsOnlyChangedWordsInsideReplacedLine() {
        val file = DiffFile("Описание", "Старый текст с фокусом.", "Старый текст с переходом.")

        val removed = file.lines.single { it.kind == '-' }
        val added = file.lines.single { it.kind == '+' }
        val oldChanged = file.highlights[removed.key].orEmpty().joinToString("") { removed.text.substring(it) }
        val newChanged = file.highlights[added.key].orEmpty().joinToString("") { added.text.substring(it) }

        assertTrue("фокусом" in oldChanged)
        assertTrue("переходом" in newChanged)
        assertFalse("Старый" in oldChanged || "Старый" in newChanged)
    }

    @Test
    fun highlightsOnlyAddedSuffixOfPairedLine() {
        val before = "Поведение выделения и фокуса."
        val after = "Поведение выделения и фокуса или переход фокуса между пунктами меню."
        val file = DiffFile("Описание", before, after)

        val added = file.lines.single { it.kind == '+' }
        val newChanged = file.highlights[added.key].orEmpty().joinToString("") { added.text.substring(it) }

        assertTrue("переход" in newChanged && "меню" in newChanged)
        assertFalse("Поведение выделения" in newChanged)
    }
}
