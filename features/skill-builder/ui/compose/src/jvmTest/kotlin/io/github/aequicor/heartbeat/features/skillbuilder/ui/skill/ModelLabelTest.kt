package io.github.aequicor.heartbeat.features.skillbuilder.ui.skill

import kotlin.test.Test
import kotlin.test.assertEquals

class ModelLabelTest {

    @Test
    fun `route id shows the model without the provider tuple`() {
        assertEquals("deepseek-flash", """["deepseek-account","deepseek-flash"]""".modelLabel())
    }

    @Test
    fun `route id applies the known model formatting`() {
        assertEquals("5.2 Sol", """["openai","gpt-5.2-sol"]""".modelLabel())
    }

    @Test
    fun `plain id is preserved`() {
        assertEquals("deepseek-flash", "deepseek-flash".modelLabel())
    }

    @Test
    fun `non-route payload is preserved`() {
        val route = """["deepseek-account","deepseek-flash","extra"]"""
        assertEquals(route, route.modelLabel())
    }
}
