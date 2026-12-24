package com.kusl.myweather.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.kusl.myweather.ui.theme.LocalMotion

@Composable
fun ForecastSkeleton(modifier: Modifier = Modifier) {
    val sweep = rememberSweep()
    Column(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Loading the forecast" },
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Bone(sweep, Modifier.size(84.dp), CircleShape)
        Bone(sweep, Modifier.width(150.dp).height(76.dp))
        Bone(sweep, Modifier.width(210.dp).height(24.dp))
        Bone(sweep, Modifier.fillMaxWidth().height(250.dp), MaterialTheme.shapes.large)
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Bone(sweep, Modifier.weight(1f).height(156.dp), MaterialTheme.shapes.large)
                Bone(sweep, Modifier.weight(1f).height(156.dp), MaterialTheme.shapes.large)
            }
        }
    }
}

@Composable
private fun Bone(sweep: State<Float>, modifier: Modifier, shape: Shape = MaterialTheme.shapes.medium) {
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier.clip(shape).drawBehind {
            val position = sweep.value * (size.width * 3) - size.width
            drawRect(
                Brush.linearGradient(
                    colors = listOf(ink.copy(alpha = 0.08f), ink.copy(alpha = 0.18f), ink.copy(alpha = 0.08f)),
                    start = Offset(position, 0f),
                    end = Offset(position + size.width, size.height),
                ),
            )
        },
    )
}

@Composable
private fun rememberSweep(): State<Float> {
    if (LocalMotion.current.reduced) return rememberUpdatedState(0.5f)
    return rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_500, easing = LinearEasing)),
        label = "shimmer sweep",
    )
}
