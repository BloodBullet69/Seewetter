package app.seewetter.scene

import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Everything the picture and the forecast ever say. The app has them translated by the resources of the phone, so that
 * another language is one more file; without an app around, as in tests and on the PC, they are German.
 */
enum class Word(val german: String) {
    NOW("jetzt"),
    FEELS("Gefühlt %1\$s°"),
    FROM("ab %1\$s"),
    UNTIL("bis %1\$s"),
    LITRE("L"),
    LITRES("Liter"),
    THUNDERSTORM("Gewitter"),
    BLIZZARD("Schneesturm"),
    HEAVY_SNOW("Starker Schneefall"),
    SNOWFALL("Schneefall"),
    SLEET("Schneeregen"),
    LIGHT_SNOW("Leichter Schneefall"),
    STORM_AND_RAIN("Sturm und Regen"),
    SHOWERS("Schauer"),
    HEAVY_RAIN("Starker Regen"),
    RAIN("Regen"),
    LIGHT_RAIN("Leichter Regen"),
    DRIZZLE("Nieselregen"),
    STORM("Sturm"),
    FOG("Nebel"),
    SUNRISE("Sonnenaufgang"),
    SUNSET("Sonnenuntergang"),
    HAZE("Dunst"),
    OVERCAST("Bedeckt"),
    WINDY("Windig"),
    CLOUDY("Wolkig"),
    CLEAR("Klar"),
    CLEAR_NIGHT("Klare Nacht"),
    FAIR("Heiter"),
    SUNNY("Sonnig"),
    NEW_YEAR("Neujahr"),
    HALLOWEEN("Halloween"),
    SAINT_NICHOLAS("Nikolaus"),
    CHRISTMAS_EVE("Heiligabend"),
    CHRISTMAS("Weihnachten"),
    NEW_YEARS_EVE("Silvester"),
    EASTER("Ostern"),
    SOME_RAIN("Etwas Regen"),
    SOME_SNOW("Etwas Schnee"),
    SNOW("Schnee"),
    RAIN_AND_THUNDER("Regen und Gewitter"),
    IN_RAIN("Regen"),
    IN_SHOWERS("Schauer"),
    IN_THUNDERSTORM("Gewitter"),
    IN_SOME_RAIN("etwas Regen"),
    IN_SOME_SNOW("etwas Schnee"),
    IN_SNOW("Schnee"),
    IN_RAIN_AND_THUNDER("Regen und Gewitter"),
    DRY_TODAY("Heute bleibt es trocken"),
    DRY_TILL_MORNING("Bis morgen früh bleibt es trocken"),
    DRY_ALL_DAY("Den ganzen Tag trocken"),
    BUT_GUSTS("%1\$s, aber Böen bis %2\$s"),
    WET_AT_NIGHT("Nachts %1\$s, tagsüber trocken"),
    INTO_NIGHT("%1\$s bis in die Nacht"),
    NO_END("%1\$s, vorerst ohne Ende"),
    WET_ALL_DAY("Den ganzen Tag %1\$s"),
    ENDS("%1\$s bis %2\$s, danach trocken"),
    PAUSES("%1\$s bis %2\$s, später noch einmal"),
    ON_AND_OFF("Ab %1\$s immer wieder %2\$s"),
    BEGINS("Ab %1\$s %2\$s"),
    LASTS("%1\$s von %2\$s bis %3\$s"),
    NORTH("Nord"),
    NORTHEAST("Nordost"),
    EAST("Ost"),
    SOUTHEAST("Südost"),
    SOUTH("Süd"),
    SOUTHWEST("Südwest"),
    WEST("West"),
    NORTHWEST("Nordwest"),
}

/** Units of a country; temperatures are a setting of their own. */
enum class Measure { METRIC, BRITISH, AMERICAN }

/** The language and the units in which everything is told. Set once by the app and whenever the phone changes them. */
object Tongue {
    @Volatile var locale: Locale = Locale.GERMANY
    @Volatile var measure: Measure = Measure.METRIC
    @Volatile var translate: (Word, Array<out Any>) -> String = { word, about -> if (about.isEmpty()) word.german else word.german.format(Locale.ROOT, *about) }

    /** With the decimal sign of the language, and without zeros at the end. The digits are always those of the picture. */
    fun number(value: Float, decimals: Int): String {
        val plain = "%.${decimals}f".format(Locale.ROOT, value)
        return (if ('.' in plain) plain.trimEnd('0').trimEnd('.') else plain).replace('.', DecimalFormatSymbols.getInstance(locale).decimalSeparator)
    }

    fun unit(snow: Boolean): String = if (measure == Measure.AMERICAN) "in" else if (snow) "cm" else Word.LITRE.say()

    /** Rounded to steps of five when it is about [gusts], which nobody knows better. */
    fun speed(kmh: Float, gusts: Boolean = false): String {
        val value = if (measure == Measure.METRIC) kmh else kmh / MILE
        return "${if (gusts) Math.round(value / 5f) * 5 else Math.round(value)} ${if (measure == Measure.METRIC) "km/h" else "mph"}"
    }

    fun distance(metres: Float): String = when {
        measure != Measure.METRIC -> (metres / 1000f / MILE).coerceAtLeast(0.1f).let { number(it, if (it < 6f) 1 else 0) + " mi" }
        metres >= 1000f -> number(metres / 1000f, if (metres < 9_500f) 1 else 0) + " km"
        else -> "${maxOf(Math.round(metres / 50f), 1) * 50} m"
    }

    private const val MILE = 1.609344f
}

fun Word.say(vararg about: Any): String = Tongue.translate(this, about)

private const val INCH = 25.4f

/** The amount of a whole spell of rain in litres, or of [snow] in centimetres: "0,4", "2,5", "7"; in America both in inches. */
fun total(amount: Float, snow: Boolean = false): String = if (Tongue.measure == Measure.AMERICAN || amount < 2.95f) precise(amount, snow) else "${Math.round(amount)}"

/** "0,4", "2,5" and "12": as exact as it is of use. */
fun precise(amount: Float, snow: Boolean = false): String {
    if (Tongue.measure != Measure.AMERICAN) return if (amount < 9.95f) Tongue.number(amount, 1) else "${Math.round(amount)}"
    val inches = if (snow) amount * 10f / INCH else amount / INCH
    return if (snow || inches >= 0.995f) Tongue.number(inches.coerceAtLeast(0.1f), 1) else Tongue.number(inches.coerceAtLeast(0.01f), 2)
}

/** "6 bis 10 Uhr" instead of "6 Uhr bis 10 Uhr": what both have in common at the end is said once. */
fun shared(from: String, to: String): String {
    val end = to.substringAfter(' ', "")
    return if (end.isNotEmpty() && from.endsWith(" $end")) from.removeSuffix(" $end") else from
}
