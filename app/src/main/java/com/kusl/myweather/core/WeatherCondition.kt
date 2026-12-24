package com.kusl.myweather.core

enum class WeatherCondition {
    Clear,
    PartlyCloudy,
    Cloudy,
    Rain,
    HeavyRain,
    Thunderstorm,
    Snow,
    Sleet,
    Fog,
    Wind,
    ;

    val scene: SkyScene
        get() = when (this) {
            Clear -> SkyScene.Clear
            PartlyCloudy -> SkyScene.PartlyCloudy
            Cloudy -> SkyScene.Cloudy
            Rain, HeavyRain -> SkyScene.Rain
            Thunderstorm -> SkyScene.Storm
            Snow, Sleet -> SkyScene.Snow
            Fog -> SkyScene.Fog
            Wind -> SkyScene.Windy
        }
}

enum class SkyScene { Clear, PartlyCloudy, Cloudy, Rain, Storm, Snow, Fog, Windy }

data class Sky(val condition: WeatherCondition, val isDaytime: Boolean)

object WeatherConditions {
    private data class Rule(val condition: WeatherCondition, val pattern: Regex)

    private fun rule(condition: WeatherCondition, pattern: String) =
        Rule(condition, Regex(pattern, RegexOption.IGNORE_CASE))

    private val textRules = listOf(
        rule(
            WeatherCondition.Thunderstorm,
            """thunder|t-?storms?\b|\btstms?\b|tornado|hurricane|tropical storm|lightning|squall""",
        ),
        rule(
            WeatherCondition.Sleet,
            """sleet|freezing (rain|drizzle|spray)|ice pellets|wintry mix|\bice\b|rain\W+(and |or )?snow|snow\W+(and |or )?rain|rain/snow""",
        ),
        rule(WeatherCondition.Snow, """snow|blizzard|flurr"""),
        rule(WeatherCondition.HeavyRain, """heavy (rain|showers|drizzle)|rain heavy|downpour"""),
        rule(WeatherCondition.Rain, """rain|shower|drizzle|sprinkle"""),
        rule(WeatherCondition.Fog, """fog|mist|haz[ey]|smok[ey]|dust|\bsand\b|volcanic ash"""),
        rule(WeatherCondition.Wind, """\bwindy\b|gale|blustery"""),
        rule(
            WeatherCondition.PartlyCloudy,
            """partly|mostly (sunny|clear)|few clouds|(increasing|decreasing) clouds|scattered""",
        ),
        rule(WeatherCondition.Cloudy, """cloud|overcast|broken"""),
        rule(WeatherCondition.Clear, """sunny|clear|\bfair\b|\bhot\b|\bcold\b|\bfrost\b"""),
        rule(WeatherCondition.Wind, """breez|\bwind"""),
    )

    private val iconRules = listOf(
        rule(WeatherCondition.Thunderstorm, """^(tsra.*|tornado|hurricane|tropical_storm)$"""),
        rule(WeatherCondition.Sleet, """^(sleet|fzra|rain_snow|rain_sleet|snow_sleet|rain_fzra|snow_fzra)$"""),
        rule(WeatherCondition.Snow, """^(snow|blizzard)$"""),
        rule(WeatherCondition.Rain, """^(rain|rain_showers|rain_showers_hi)$"""),
        rule(WeatherCondition.Fog, """^(fog|haze|smoke|dust)$"""),
        rule(WeatherCondition.Wind, """^wind_.*$"""),
        rule(WeatherCondition.PartlyCloudy, """^(few|sct)$"""),
        rule(WeatherCondition.Cloudy, """^(bkn|ovc)$"""),
        rule(WeatherCondition.Clear, """^(skc|hot|cold)$"""),
    )

    private val iconPath = Regex("""/icons/\w+/(day|night)/([^?]+)""")

    fun classify(text: String?, iconUrl: String? = null): WeatherCondition =
        fromText(text) ?: fromIcon(iconUrl) ?: WeatherCondition.Cloudy

    fun sky(text: String?, iconUrl: String?, isDaytime: Boolean): Sky = Sky(classify(text, iconUrl), isDaytime)

    fun daytimeFromIcon(iconUrl: String?): Boolean? =
        iconUrl?.let(iconPath::find)?.groupValues?.get(1)?.let { it == "day" }

    private fun fromText(text: String?): WeatherCondition? {
        if (text.isNullOrBlank()) return null
        return textRules.firstOrNull { it.pattern.containsMatchIn(text) }?.condition
    }

    private fun fromIcon(iconUrl: String?): WeatherCondition? {
        val tokens = iconUrl?.let(iconPath::find)?.groupValues?.get(2)
            ?.split('/')
            ?.map { it.substringBefore(',') }
            .orEmpty()
        return iconRules.firstOrNull { rule -> tokens.any(rule.pattern::matches) }?.condition
    }
}
