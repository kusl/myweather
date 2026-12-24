package com.kusl.myweather.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.UnitFormatter
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.CurrentObservation
import com.kusl.myweather.domain.model.CurrentReading
import com.kusl.myweather.domain.model.DayRange
import com.kusl.myweather.domain.model.ForecastPeriod
import com.kusl.myweather.domain.model.ReadingSource
import com.kusl.myweather.domain.model.sky
import com.kusl.myweather.domain.model.temperatureF
import com.kusl.myweather.ui.theme.LocalMotion
import com.kusl.myweather.ui.theme.LocalUnits
import com.kusl.myweather.ui.theme.Thermal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ForecastCard(
    reading: CurrentReading,
    range: DayRange,
    observation: CurrentObservation?,
    times: WeatherTimeFormatter,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val units = LocalUnits.current
    val interactions = remember { MutableInteractionSource() }
    val shape = MaterialTheme.shapes.extraLarge
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .springyPress(interactions)
                .clip(shape)
                .clickable(
                    interactionSource = interactions,
                    indication = ripple(),
                    onClickLabel = "Open full forecast",
                    role = Role.Button,
                    onClick = onOpenDetails,
                )
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WeatherGlyph(reading.sky, 84.dp)
            RollingTemperature(units.degrees(reading.temperatureF))
            Text(reading.summary, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            heroLine(reading, range, units)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text(
                text = provenance(reading.source, observation, times),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(
                modifier = Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                reading.period.probabilityOfPrecipitation?.let { Pill("$it% precip") }
                "${units.windText(reading.period.windSpeed)} ${reading.period.windDirection}".trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { Pill("Wind $it") }
                Pill(reading.period.name.ifBlank { "Details" })
            }
        }
    }
}

@Composable
private fun RollingTemperature(text: String) {
    val still = LocalMotion.current.reduced
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            if (still) {
                fadeIn(tween(120)) togetherWith fadeOut(tween(120))
            } else {
                (slideInVertically { it / 3 } + fadeIn()) togetherWith (slideOutVertically { -it / 3 } + fadeOut())
            }
        },
        label = "temperature",
    ) { value ->
        Text(value, style = MaterialTheme.typography.displayLarge, maxLines = 1)
    }
}

private fun heroLine(reading: CurrentReading, range: DayRange, units: UnitFormatter): String? = listOfNotNull(
    reading.feelsLike?.let { "Feels like ${units.degrees(it.temperatureF)}" },
    range.highF?.let { "High ${units.degrees(it)}" },
    range.lowF?.let { "Low ${units.degrees(it)}" },
).takeIf { it.isNotEmpty() }?.joinToString("  \u00B7  ")

private fun provenance(source: ReadingSource, observation: CurrentObservation?, times: WeatherTimeFormatter): String =
    when (source) {
        ReadingSource.Observed -> {
            val place = observation?.stationId?.let { "Measured at $it" } ?: "Measured nearby"
            val age = observation?.observedAtMs?.let(times::age)
            listOfNotNull(place, age).joinToString(" \u00B7 ")
        }
        ReadingSource.HourlyForecast -> "Forecast for this hour"
        ReadingSource.PeriodForecast -> "Forecast for this period"
    }

@Composable
fun UpcomingPeriods(
    periods: List<ForecastPeriod>,
    onPeriodSelected: (ForecastPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (periods.isEmpty()) return
    val units = LocalUnits.current
    GlassCard(modifier.fillMaxWidth()) {
        SectionTitle("Coming up")
        periods.forEachIndexed { index, period ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            PeriodRow(period.name, period, units, onClick = { onPeriodSelected(period) })
        }
    }
}

@Composable
fun PeriodRow(title: String, period: ForecastPeriod, units: UnitFormatter, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "Open details", role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WeatherGlyph(period.sky, 30.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = period.shortForecast,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        period.probabilityOfPrecipitation?.takeIf { it > 0 }?.let {
            Text(
                text = "$it%",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Row(
            modifier = Modifier.widthIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Thermal.color(period.temperatureF)))
            Text(units.degrees(period.temperatureF), style = MaterialTheme.typography.titleMedium)
        }
    }
}
