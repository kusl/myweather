package com.kusl.myweather.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.kusl.myweather.core.Sky
import com.kusl.myweather.ui.theme.LocalGlyphColors

@Composable
fun WeatherGlyph(sky: Sky, size: Dp, modifier: Modifier = Modifier, description: String? = null) {
    val colors = LocalGlyphColors.current
    val described = if (description == null) {
        Modifier
    } else {
        Modifier.semantics {
            contentDescription = description
            role = Role.Image
        }
    }
    Canvas(modifier.size(size).then(described)) {
        drawWeatherGlyph(sky, colors, Offset.Zero, this.size.minDimension)
    }
}
