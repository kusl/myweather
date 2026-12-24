package com.kusl.myweather.core

import com.kusl.myweather.core.WeatherCondition.Clear
import com.kusl.myweather.core.WeatherCondition.Cloudy
import com.kusl.myweather.core.WeatherCondition.Fog
import com.kusl.myweather.core.WeatherCondition.HeavyRain
import com.kusl.myweather.core.WeatherCondition.PartlyCloudy
import com.kusl.myweather.core.WeatherCondition.Rain
import com.kusl.myweather.core.WeatherCondition.Sleet
import com.kusl.myweather.core.WeatherCondition.Snow
import com.kusl.myweather.core.WeatherCondition.Thunderstorm
import com.kusl.myweather.core.WeatherCondition.Wind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherConditionTest {

    @Test
    fun `classifies phrases NWS really uses`() {
        val phrases = mapOf(
            "Sunny" to Clear,
            "Clear" to Clear,
            "Fair" to Clear,
            "Hot" to Clear,
            "Mostly Sunny" to PartlyCloudy,
            "Mostly Clear" to PartlyCloudy,
            "Partly Cloudy" to PartlyCloudy,
            "Partly Sunny" to PartlyCloudy,
            "A Few Clouds" to PartlyCloudy,
            "Mostly Cloudy" to Cloudy,
            "Overcast" to Cloudy,
            "Cloudy" to Cloudy,
            "Chance Rain Showers" to Rain,
            "Slight Chance Light Rain" to Rain,
            "Scattered Showers" to Rain,
            "Areas Of Drizzle" to Rain,
            "Heavy Rain" to HeavyRain,
            "Rain Heavy" to HeavyRain,
            "Chance Showers And Thunderstorms" to Thunderstorm,
            "Isolated T-storms" to Thunderstorm,
            "Partly Sunny then Chance Showers And Thunderstorms" to Thunderstorm,
            "Tornado" to Thunderstorm,
            "Tropical Storm Conditions Possible" to Thunderstorm,
            "Snow Showers Likely" to Snow,
            "Blizzard" to Snow,
            "Chance Flurries" to Snow,
            "Patchy Blowing Snow" to Snow,
            "Wintry Mix" to Sleet,
            "Freezing Rain" to Sleet,
            "Rain And Snow Likely" to Sleet,
            "Chance Rain/Snow" to Sleet,
            "Sleet" to Sleet,
            "Mostly Cloudy then Patchy Fog" to Fog,
            "Areas Of Smoke" to Fog,
            "Haze" to Fog,
            "Fog/Mist" to Fog,
            "Sunny and Windy" to Wind,
            "Breezy" to Wind,
            "Partly Cloudy and Breezy" to PartlyCloudy,
        )
        phrases.forEach { (phrase, expected) ->
            assertEquals(phrase, expected, WeatherConditions.classify(phrase))
        }
    }

    @Test
    fun `the icon path is used only when the words say nothing`() {
        val icon = "https://api.weather.gov/icons/land/night/tsra_hi,40/rain,20?size=medium"
        assertEquals(Thunderstorm, WeatherConditions.classify("", icon))
        assertEquals(Thunderstorm, WeatherConditions.classify(null, icon))
        assertEquals(Clear, WeatherConditions.classify("Clear", icon))
        assertEquals(Snow, WeatherConditions.classify(null, "https://api.weather.gov/icons/land/day/snow?size=small"))
        assertEquals(Wind, WeatherConditions.classify(null, "https://api.weather.gov/icons/land/day/wind_sct"))
        assertEquals(PartlyCloudy, WeatherConditions.classify(null, "https://api.weather.gov/icons/land/day/few"))
        assertEquals(Cloudy, WeatherConditions.classify(null, null))
    }

    @Test
    fun `day and night are kept apart`() {
        assertEquals(Sky(Clear, false), WeatherConditions.sky("Clear", null, isDaytime = false))
        assertEquals(Sky(Clear, true), WeatherConditions.sky("Sunny", null, isDaytime = true))
        assertEquals(false, WeatherConditions.daytimeFromIcon("https://api.weather.gov/icons/land/night/skc"))
        assertEquals(true, WeatherConditions.daytimeFromIcon("https://api.weather.gov/icons/land/day/skc"))
        assertNull(WeatherConditions.daytimeFromIcon("https://example.org/x.png"))
    }

    @Test
    fun `every condition has a sky scene`() {
        assertEquals(SkyScene.Storm, Thunderstorm.scene)
        assertEquals(SkyScene.Rain, HeavyRain.scene)
        assertEquals(SkyScene.Snow, Sleet.scene)
        assertEquals(SkyScene.entries.toSet(), WeatherCondition.entries.map { it.scene }.toSet())
    }
}
