package com.kusl.myweather.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.kusl.myweather.core.WeatherTimeFormatter
import com.kusl.myweather.domain.model.AlertCheck
import com.kusl.myweather.domain.model.AlertSeverity
import com.kusl.myweather.domain.model.WeatherAlert
import com.kusl.myweather.ui.AppIcons
import com.kusl.myweather.ui.theme.LocalDarkSky
import com.kusl.myweather.ui.theme.LocalMotion

private data class AlertColors(val container: Color, val ink: Color, val accent: Color)

@Composable
private fun alertColors(level: AlertSeverity): AlertColors {
    val dark = LocalDarkSky.current
    return when (level) {
        AlertSeverity.Extreme ->
            if (dark) AlertColors(Color(0xFF5E0B22), Color(0xFFFFE9ED), Color(0xFFFF7A95))
            else AlertColors(Color(0xFFFFD6DE), Color(0xFF4A0014), Color(0xFFB00036))
        AlertSeverity.Severe ->
            if (dark) AlertColors(Color(0xFF5F1D08), Color(0xFFFFEBE3), Color(0xFFFF9466))
            else AlertColors(Color(0xFFFFDDCF), Color(0xFF441300), Color(0xFFB93B00))
        AlertSeverity.Moderate ->
            if (dark) AlertColors(Color(0xFF4A3500), Color(0xFFFFF1D0), Color(0xFFFFCB4D))
            else AlertColors(Color(0xFFFFE9B8), Color(0xFF332300), Color(0xFF7A5600))
        AlertSeverity.Minor, AlertSeverity.Unknown ->
            if (dark) AlertColors(Color(0xFF123A55), Color(0xFFE4F3FF), Color(0xFF8ACBFF))
            else AlertColors(Color(0xFFD4EAFB), Color(0xFF06283E), Color(0xFF0B5C94))
    }
}

@Composable
fun AlertsBanner(
    alerts: List<WeatherAlert>,
    check: AlertCheck,
    times: WeatherTimeFormatter,
    nowMs: Long,
    onCopy: (WeatherAlert) -> Unit,
    onShare: (WeatherAlert) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val expansion = remember { mutableStateMapOf<String, Boolean>() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AlertCheckNote(check, hasAlerts = alerts.isNotEmpty(), times = times, onRetry = onRetry)
        alerts.forEachIndexed { index, alert ->
            val expanded = expansion[alert.id] ?: (index == 0)
            AlertCard(
                alert = alert,
                expanded = expanded,
                times = times,
                isOver = alert.isOver(nowMs),
                onToggle = { expansion[alert.id] = !expanded },
                onCopy = { onCopy(alert) },
                onShare = { onShare(alert) },
            )
        }
    }
}

@Composable
private fun AlertCheckNote(check: AlertCheck, hasAlerts: Boolean, times: WeatherTimeFormatter, onRetry: () -> Unit) {
    val note = when (check) {
        AlertCheck.NotChecked -> null
        AlertCheck.Failed -> "Couldn't check for weather alerts. There may be active alerts that aren't shown here."
        is AlertCheck.Checked -> {
            val age = times.age(check.freshness.retrievedAtMs)
            when {
                !check.freshness.isStale -> if (hasAlerts) "Alerts checked $age" else null
                hasAlerts -> "Couldn't check for new alerts. These are from $age and may be out of date."
                else -> "Couldn't check for new alerts. There were none $age."
            }
        }
    } ?: return
    val needsRetry = check is AlertCheck.Failed || (check as? AlertCheck.Checked)?.freshness?.isStale == true
    GlassCard(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(start = 14.dp, end = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (needsRetry) AppIcons.Warning else AppIcons.Info, contentDescription = null, Modifier.size(18.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
            if (needsRetry) TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlertCard(
    alert: WeatherAlert,
    expanded: Boolean,
    times: WeatherTimeFormatter,
    isOver: Boolean,
    onToggle: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    val colors = alertColors(alert.level)
    val still = LocalMotion.current.reduced
    val urgent = alert.level <= AlertSeverity.Severe && !isOver
    val edge = breathingEdge(active = urgent && !still)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(colors.container)
            .drawWithContent {
                drawContent()
                val width = (if (urgent) 3.dp else 1.5.dp).toPx()
                val corner = CornerRadius(26.dp.toPx() - width / 2)
                drawRoundRect(
                    color = colors.accent.copy(alpha = edge.value),
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = corner,
                    style = Stroke(width),
                )
            }
            .animateContentSize(if (still) snap() else spring(stiffness = 380f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = if (expanded) "Collapse alert" else "Read full alert",
                    role = Role.Button,
                    onClick = onToggle,
                )
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIcons.Warning, contentDescription = null, tint = colors.accent, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = alert.event,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.ink,
                    modifier = Modifier.semantics { heading() },
                )
                timing(alert, times)?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                }
                alert.areaDesc?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                FlowRow(
                    modifier = Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    badges(alert).forEach { Pill(it, container = colors.accent.copy(alpha = 0.18f), content = colors.ink) }
                }
            }
            Icon(
                imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                contentDescription = null,
                tint = colors.ink,
            )
        }
        if (expanded) AlertBody(alert, colors, times, onCopy, onShare)
    }
}

@Composable
private fun AlertBody(
    alert: WeatherAlert,
    colors: AlertColors,
    times: WeatherTimeFormatter,
    onCopy: () -> Unit,
    onShare: () -> Unit,
) {
    Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 12.dp)) {
        HorizontalDivider(color = colors.accent.copy(alpha = 0.45f), modifier = Modifier.padding(bottom = 14.dp))
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                alert.headline?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = colors.ink)
                }
                Text(alert.description, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                alert.instruction?.takeIf { it.isNotBlank() }?.let {
                    Column {
                        Text("What to do", style = MaterialTheme.typography.titleSmall, color = colors.accent)
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.ink)
                    }
                }
            }
        }
        Text(
            text = footer(alert, times),
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink,
            modifier = Modifier.padding(top = 14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onCopy) { Text("Copy full text", color = colors.accent) }
            TextButton(onClick = onShare) { Text("Share", color = colors.accent) }
        }
    }
}

@Composable
private fun breathingEdge(active: Boolean): State<Float> {
    if (!active) return rememberUpdatedState(0.85f)
    return rememberInfiniteTransition(label = "alert").animateFloat(
        initialValue = 0.40f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_900), RepeatMode.Reverse),
        label = "alert edge",
    )
}

private fun timing(alert: WeatherAlert, times: WeatherTimeFormatter): String? {
    val start = times.begins(alert.begins)
    val finish = if (alert.ends != null) times.ends(alert.ends) else times.expires(alert.expires)
    val isPast = finish != null && (finish.startsWith("Ended") || finish.startsWith("Expired"))
    return listOfNotNull(start.takeUnless { isPast }, finish).takeIf { it.isNotEmpty() }?.joinToString(" \u00B7 ")
}

private fun badges(alert: WeatherAlert): List<String> = listOfNotNull(
    alert.severity.known(),
    alert.urgency.known(),
    alert.certainty.known(),
    alert.response?.known()?.takeUnless { it.equals("None", ignoreCase = true) },
    alert.messageType?.takeIf { it.equals("Update", ignoreCase = true) }?.let { "Updated" },
)

private fun String.known(): String? = takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }

private fun footer(alert: WeatherAlert, times: WeatherTimeFormatter): String = listOfNotNull(
    alert.senderName?.takeIf { it.isNotBlank() },
    times.dayAndTime(alert.sent)?.let { "Issued $it" },
    times.dayAndTime(alert.begins)?.let { "Starts $it" },
    times.dayAndTime(alert.finishes)?.let { "Until $it" },
).joinToString("\n")
