package com.kusl.myweather.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientSkyTest {

    @Test
    fun `sun disc colors share the color space of the glow`() {
        listOf(ColorSpaces.DisplayP3, ColorSpaces.Srgb).forEach { space ->
            val glow = Color(red = 1f, green = 0.82f, blue = 0.48f, alpha = 1f, colorSpace = space)
            assertEquals(listOf(space, space), sunDisc(glow).map { it.colorSpace })
        }
    }
}
