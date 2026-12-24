package com.kusl.myweather.ui.dashboard

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kusl.myweather.R
import com.kusl.myweather.core.Sky
import com.kusl.myweather.core.WeatherCondition
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.components.WeatherGlyph
import com.kusl.myweather.ui.theme.LocalMotion

@Composable
fun WelcomeHero(
    isLocating: Boolean,
    isDaytime: Boolean,
    padding: PaddingValues,
    onUseLocation: () -> Unit,
    onEnterCoordinates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val float = floating()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        WeatherGlyph(
            sky = Sky(WeatherCondition.PartlyCloudy, isDaytime),
            size = 176.dp,
            modifier = Modifier.graphicsLayer { translationY = float.value * density },
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onUseLocation,
            enabled = !isLocating,
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(56.dp),
        ) {
            Icon(AppIcons.MyLocation, contentDescription = null, modifier = Modifier.padding(end = 10.dp))
            Text(stringResource(if (isLocating) R.string.finding_location else R.string.use_my_location))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onEnterCoordinates,
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(56.dp),
        ) { Text(stringResource(R.string.enter_coordinates)) }
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.welcome_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
    }
}

@Composable
private fun floating(): State<Float> {
    if (LocalMotion.current.reduced) return rememberUpdatedState(0f)
    return rememberInfiniteTransition(label = "welcome").animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(3_200), RepeatMode.Reverse),
        label = "welcome float",
    )
}
