package com.kusl.myweather.core

import java.util.Locale
import kotlin.math.roundToInt

enum class TemperatureUnit(val symbol: String) { Fahrenheit("\u00B0F"), Celsius("\u00B0C") }

enum class WindUnit(val symbol: String, val perMph: Double) {
    Mph("mph", 1.0),
    KilometersPerHour("km/h", 1.609_344),
    MetersPerSecond("m/s", 0.447_04),
}

enum class PressureUnit(val symbol: String) { InchesOfMercury("inHg"), Hectopascals("hPa") }

enum class DistanceUnit(val symbol: String) { Miles("mi"), Kilometers("km") }

data class UnitPreferences(
    val temperature: TemperatureUnit = TemperatureUnit.Fahrenheit,
    val wind: WindUnit = WindUnit.Mph,
    val pressure: PressureUnit = PressureUnit.InchesOfMercury,
    val distance: DistanceUnit = DistanceUnit.Miles,
)

class UnitFormatter(
    val preferences: UnitPreferences = UnitPreferences(),
    private val locale: Locale = Locale.US,
) {
    fun temperatureValue(fahrenheit: Double): Double = when (preferences.temperature) {
        TemperatureUnit.Fahrenheit -> fahrenheit
        TemperatureUnit.Celsius -> (fahrenheit - 32.0) * 5.0 / 9.0
    }

    fun degrees(fahrenheit: Double): String = "${temperatureValue(fahrenheit).roundToInt()}\u00B0"

    fun temperature(fahrenheit: Double): String =
        "${temperatureValue(fahrenheit).roundToInt()}${preferences.temperature.symbol}"

    fun wind(mph: Double): String = "${(mph * preferences.wind.perMph).roundToInt()} ${preferences.wind.symbol}"

    fun windValue(mph: Double): String = (mph * preferences.wind.perMph).roundToInt().toString()

    fun windText(nwsWind: String): String {
        if (preferences.wind == WindUnit.Mph || !nwsWind.contains("mph", ignoreCase = true)) return nwsWind
        return NUMBER.replace(nwsWind) { match ->
            (match.value.toDouble() * preferences.wind.perMph).roundToInt().toString()
        }.replace(MPH, preferences.wind.symbol)
    }

    fun pressure(inHg: Double): String = "${pressureValue(inHg)} ${preferences.pressure.symbol}"

    fun pressureValue(inHg: Double): String = when (preferences.pressure) {
        PressureUnit.InchesOfMercury -> String.format(locale, "%.2f", inHg)
        PressureUnit.Hectopascals -> String.format(locale, "%d", (inHg * HPA_PER_INHG).roundToInt())
    }

    fun distance(miles: Double): String = "${distanceValue(miles)} ${preferences.distance.symbol}"

    fun distanceValue(miles: Double): String {
        val value = if (preferences.distance == DistanceUnit.Miles) miles else miles * KM_PER_MILE
        val pattern = if (value < 10.0 && value.roundToInt().toDouble() != value) "%.1f" else "%.0f"
        return String.format(locale, pattern, value)
    }

    fun roughly(meters: Double): String {
        val isMetric = preferences.distance == DistanceUnit.Kilometers
        val value = if (isMetric) meters else meters * FEET_PER_METER
        val step = if (isMetric) 10 else 50
        val symbol = if (isMetric) "m" else "ft"
        val rounded = (value / step).roundToInt() * step
        return when {
            rounded == 0 -> "under $step $symbol"
            rounded < SHORT_DISTANCE -> "about $rounded $symbol"
            else -> "about ${distance(meters / (KM_PER_MILE * 1000))}"
        }
    }

    companion object {
        private const val FEET_PER_METER = 3.280_84
        private const val SHORT_DISTANCE = 1_000
        const val HPA_PER_INHG = 33.863_886_667
        const val KM_PER_MILE = 1.609_344
        private val NUMBER = Regex("""\d+(\.\d+)?""")
        private val MPH = Regex("mph", RegexOption.IGNORE_CASE)

        fun toFahrenheit(value: Double, unit: String): Double =
            if (unit.trim().endsWith("C", ignoreCase = true)) value * 9.0 / 5.0 + 32.0 else value
    }
}
