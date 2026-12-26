package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.readableOnLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadableAccentTest {
    @Test
    fun `accent words can be read on a light card in every theme`() {
        AppThemeStyle.entries.forEach { style ->
            val ink = readableOnLight(style.previewPrimary)
            assertTrue(style.name, 0.95f / (ink.luminance() + 0.05f) >= 4.5f)
        }
        assertEquals("a dark accent stays as it is", Color.Black, readableOnLight(Color.Black))
    }
}
