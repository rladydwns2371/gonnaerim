package com.gonnaerim.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 색을 바꿔도 읽히는지, 뜻이 다른 색이 다시 합쳐지지 않는지 지킨다(docs/DESIGN_SYSTEM.md). */
class ColorTokensTest {
    private val themes = mapOf("light" to LightColors, "dark" to DarkColors)

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test fun `text is readable on every background it is used on`() = themes.forEach { (name, c) ->
        mapOf(
            "brand" to (c.onBrand to c.brand), "brand muted" to (c.onBrandMuted to c.brand),
            "brand success" to (c.onBrandSuccess to c.brand), "brand estimated" to (c.onBrandEstimated to c.brand),
            "action" to (c.onPrimaryAction to c.primaryAction), "action text" to (c.actionText to c.background), "action text on surface" to (c.actionText to c.surface),
            "secondary" to (c.secondaryAction to c.background), "selection" to (c.onSelection to c.selection),
            "text" to (c.text to c.background), "muted" to (c.muted to c.background), "muted on surface" to (c.muted to c.surface),
            "success" to (c.success to c.background), "estimated" to (c.estimated to c.background), "estimated on surface" to (c.estimated to c.surface),
            "error" to (c.error to c.background), "disabled" to (c.onDisabled to c.disabled),
        ).forEach { (what, p) -> assertTrue("$name $what ${contrast(p.first, p.second)}", contrast(p.first, p.second) >= 4.5) }
    }

    @Test fun `board signals are easier to read than ordinary text`() = themes.forEach { (name, c) ->
        assertTrue("$name prepare", contrast(c.onPrepare, c.prepare) >= 7.0)
        assertTrue("$name urgent", contrast(c.onUrgent, c.urgent) >= 5.5)
    }

    @Test fun `input borders are visible`() = themes.forEach { (name, c) ->
        assertTrue(name, contrast(c.fieldBorder, c.background) >= 3.0)
    }

    @Test fun `urgent is not used for anything else`() = themes.forEach { (name, c) ->
        listOf(c.brand, c.primaryAction, c.actionText, c.secondaryAction, c.selection, c.focus, c.success, c.estimated, c.prepare, c.error)
            .forEach { assertNotEquals(name, c.urgent, it) }
    }

    @Test fun `urgent looks the same day and night`() = assertEquals(LightColors.urgent, DarkColors.urgent)
}
