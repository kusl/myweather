package com.kusl.myweather.domain.model

import com.kusl.myweather.core.UtcTimestamp
import kotlinx.serialization.Serializable

enum class AlertSeverity { Extreme, Severe, Moderate, Minor, Unknown }

@Serializable
data class WeatherAlert(
    val id: String,
    val event: String,
    val severity: String,
    val urgency: String,
    val certainty: String,
    val headline: String?,
    val description: String,
    val instruction: String?,
    val areaDesc: String?,
    val onset: String?,
    val expires: String?,
    val ends: String?,
    val senderName: String?,
    val sent: String? = null,
    val effective: String? = null,
    val category: String? = null,
    val response: String? = null,
    val messageType: String? = null,
) {
    val level: AlertSeverity get() = AlertSeverity.entries[severityRank(severity)]

    val begins: String? get() = onset ?: effective ?: sent

    val finishes: String? get() = ends ?: expires

    fun isOver(nowMs: Long): Boolean = UtcTimestamp.parse(finishes)?.let { it <= nowMs } ?: false

    fun verbatimText(): String = listOfNotNull(
        event,
        headline?.takeIf { it.isNotBlank() },
        areaDesc?.takeIf { it.isNotBlank() }?.let { "Area: $it" },
        begins?.let { "Begins: $it" },
        finishes?.let { "Ends: $it" },
        description.takeIf { it.isNotBlank() },
        instruction?.takeIf { it.isNotBlank() },
        senderName?.takeIf { it.isNotBlank() },
    ).joinToString("\n\n")

    companion object {
        fun severityRank(severity: String): Int = when (severity.trim().lowercase()) {
            "extreme" -> 0
            "severe" -> 1
            "moderate" -> 2
            "minor" -> 3
            else -> 4
        }
    }
}
