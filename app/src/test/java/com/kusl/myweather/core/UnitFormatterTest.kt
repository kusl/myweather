package com.kusl.myweather.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class UnitFormatterTest {

    private val us = UnitFormatter()
    private val metric = UnitFormatter(
        UnitPreferences(
            TemperatureUnit.Celsius,
            WindUnit.KilometersPerHour,
            PressureUnit.Hectopascals,
            DistanceUnit.Kilometers,
        ),
    )

    @Test
    fun `temperature converts and rounds`() {
        assertEquals("81\u00B0F", us.temperature(81.0))
        assertEquals("0\u00B0C", metric.temperature(32.0))
        assertEquals("27\u00B0", metric.degrees(81.0))
        assertEquals("-40\u00B0C", metric.temperature(-40.0))
        assertEquals("0\u00B0", us.degrees(-0.3))
    }

    @Test
    fun `wind converts`() {
        val metersPerSecond = UnitFormatter(UnitPreferences(wind = WindUnit.MetersPerSecond))
        assertEquals("10 mph", us.wind(10.0))
        assertEquals("16 km/h", metric.wind(10.0))
        assertEquals("4 m/s", metersPerSecond.wind(10.0))
    }

    @Test
    fun `wind phrases from NWS are converted in place`() {
        assertEquals("5 to 10 mph", us.windText("5 to 10 mph"))
        assertEquals("8 to 16 km/h", metric.windText("5 to 10 mph"))
        assertEquals("Calm", metric.windText("Calm"))
    }

    @Test
    fun `pressure converts`() {
        assertEquals("30.02 inHg", us.pressure(30.02))
        assertEquals("1017 hPa", metric.pressure(30.02))
    }

    @Test
    fun `distance keeps a decimal only when it matters`() {
        assertEquals("10 mi", us.distance(10.0))
        assertEquals("2.5 mi", us.distance(2.5))
        assertEquals("3 mi", us.distance(3.0))
        assertEquals("16 km", metric.distance(10.0))
        assertEquals("4.0 km", metric.distance(2.5))
    }

    @Test
    fun `short distances are only as exact as the grid is`() {
        assertEquals("under 50 ft", us.roughly(5.0))
        assertEquals("about 450 ft", us.roughly(140.0))
        assertEquals("about 950 ft", us.roughly(290.0))
        assertEquals("about 0.2 mi", us.roughly(304.0))
        assertEquals("about 1.2 mi", us.roughly(2_000.0))
        assertEquals("under 10 m", metric.roughly(4.0))
        assertEquals("about 140 m", metric.roughly(142.0))
        assertEquals("about 1.2 km", metric.roughly(1_240.0))
    }

    @Test
    fun `decimals follow the locale it was given`() {
        val german = UnitFormatter(locale = Locale.GERMANY)
        assertEquals("30,02 inHg", german.pressure(30.02))
        assertEquals("30.02 inHg", us.pressure(30.02))
    }

    @Test
    fun `source units are normalised to fahrenheit`() {
        assertEquals(68.0, UnitFormatter.toFahrenheit(20.0, "C"), 1e-9)
        assertEquals(68.0, UnitFormatter.toFahrenheit(20.0, "wmoUnit:degC"), 1e-9)
        assertEquals(20.0, UnitFormatter.toFahrenheit(20.0, "F"), 1e-9)
    }
}
