package app.seewetter.desktop

import app.seewetter.scene.Clock
import app.seewetter.scene.DigitSize
import app.seewetter.scene.Frequency
import app.seewetter.scene.Look
import app.seewetter.scene.Period
import app.seewetter.scene.Preferences
import app.seewetter.scene.RainUnit
import app.seewetter.scene.SignSpot
import app.seewetter.scene.SnowUnit
import app.seewetter.scene.Strip
import app.seewetter.scene.Tongue
import app.seewetter.scene.WindUnit
import java.util.Locale

/** What lake.h calls the settings; whatever is unknown or makes no sense keeps its usual value. */
internal class Settings private constructor(private val values: Map<String, String>) {
    private fun <T> choice(key: String, usual: T, vararg others: Pair<String, T>): T {
        val chosen = values[key]?.lowercase()
        return if (others.any { it.first == chosen }) others.first { it.first == chosen }.second else usual
    }

    val place = values["place"].orEmpty()
    val fahrenheit = choice("degrees", false, "fahrenheit" to true)
    val language = values["language"]?.lowercase()?.takeIf { it in Phrases.languages } ?: "en"
    private val rain = choice("rain", RainUnit.LITRES, "millimetres" to RainUnit.MILLIMETRES, "inches" to RainUnit.INCHES)
    private val wind = choice("wind", WindUnit.KMH, "m/s" to WindUnit.MS, "mph" to WindUnit.MPH)

    /** What the strip covers, or null without one. */
    private val period = choice("strip", Period.HALF, "20 hours" to Period.AHEAD, "day" to Period.DAY, "off" to null)
    val strip = period != null

    /** Columns for the strip, so that its bars stand equally far apart in all three. */
    val columns = when (period) { Period.AHEAD -> 250; Period.DAY -> 280; else -> 168 }

    /** Place, weather and number are a block of their own, so the card carries only the strip. */
    val preferences = Preferences(
        Frequency((values["animals"]?.toIntOrNull() ?: 40).coerceIn(0, 100)),
        look = Look(
            digits = DigitSize.NONE, place = false, condition = false, signs = SignSpot.NONE, strip = Strip.DETAILED, period = period ?: Period.HALF,
            // "22 Uhr" makes sense in German only.
            clock = if (values["clock"] == "12") Clock.ENGLISH else if (language == "de") Clock.GERMAN else Clock.COLON,
        ),
    )

    private val phrases = Phrases.of(language)

    /** From now on everything is said in this language and in these units: they belong to all of the program. */
    fun speak() {
        Tongue.locale = Locale(language)
        Tongue.rain = rain
        Tongue.snow = if (rain == RainUnit.INCHES) SnowUnit.INCHES else SnowUnit.CENTIMETRES
        Tongue.wind = wind
        // None of the few words here has a gap to fill.
        Tongue.translate = { word, _ -> phrases[word] ?: word.german }
    }

    companion object {
        /** Lines "key = value". */
        fun of(text: String) = Settings(text.lines().filter { '=' in it }.associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim() })
    }
}
