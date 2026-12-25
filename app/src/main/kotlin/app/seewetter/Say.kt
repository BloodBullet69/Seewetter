package app.seewetter

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.icu.util.LocaleData
import android.icu.util.ULocale
import android.os.LocaleList
import android.text.format.DateFormat
import android.view.View
import androidx.annotation.StringRes
import app.seewetter.scene.Clock
import app.seewetter.scene.Look
import app.seewetter.scene.Preferences
import app.seewetter.scene.RainUnit
import app.seewetter.scene.SnowUnit
import app.seewetter.scene.Tongue
import app.seewetter.scene.WindUnit
import java.text.DateFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Knows the language of the app and tells it to everything that draws or speaks. */
class SeewetterApp : Application() {
    /** Has the texts in that language. */
    @Volatile
    lateinit var words: Context
        private set

    val spoken: Locale get() = words.resources.configuration.locales[0]

    override fun onCreate() {
        super.onCreate()
        app = this
        listen()
    }

    override fun onConfigurationChanged(new: Configuration) {
        super.onConfigurationChanged(new)
        relearn()
    }

    /** The language may have changed: if so, the widgets follow. */
    fun relearn() {
        val before = spoken
        listen()
        if (before != spoken) LakeWidget.redraw(this, LakeWidget.ids(this))
    }

    /**
     * Also after another unit has been chosen, and before every picture. The own configuration cannot be trusted: once
     * the last page is closed, Android puts it back to the language of the phone, even if another one is chosen for the app.
     */
    fun listen() {
        val asked = getSystemService(LocaleManager::class.java).run { listOf(applicationLocales, systemLocales) }.flatMap { list -> List(list.size()) { list[it] } }
        words = createConfigurationContext(Configuration().apply { setLocales(LocaleList(*asked.distinct().toTypedArray())) })
        Tongue.locale = spoken
        Tongue.leftward = words.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        // Latin letters are at home in the clocks of all other languages here.
        Tongue.halves = if (Tongue.leftward) DateFormatSymbols.getInstance(spoken).amPmStrings.let { it[0] to it[1] } else "am" to "pm"
        // What has been chosen here counts first, then the settings of the phone, then what is usual in the country. German goes with litres and kilometres everywhere.
        val store = Store(this)
        val (inches, miles) = if (german()) false to false else when (home().getUnicodeLocaleType("ms")) {
            "metric" -> false to false
            "uksystem" -> false to true
            "ussystem" -> true to true
            else -> LocaleData.getMeasurementSystem(ULocale.forLocale(home())).let { (it == LocaleData.MeasurementSystem.US) to (it != LocaleData.MeasurementSystem.SI) }
        }
        Tongue.rain = store.rain ?: if (inches) RainUnit.INCHES else if (german()) RainUnit.LITRES else RainUnit.MILLIMETRES
        Tongue.snow = store.snow ?: if (inches) SnowUnit.INCHES else SnowUnit.CENTIMETRES
        Tongue.wind = store.wind ?: if (miles) WindUnit.MPH else WindUnit.KMH
        Tongue.translate = { word, about -> say(word.id(), *about) }
    }

    companion object {
        lateinit var app: SeewetterApp
            private set
    }
}

/** A text in the language of the app. */
fun say(@StringRes text: Int, vararg about: Any): String = SeewetterApp.app.words.run { if (about.isEmpty()) getString(text) else getString(text, *about.map { "$it" }.toTypedArray()) }

/** Units and clock are those of the country, even if the app is told to speak another language. */
private fun home(): Locale = SeewetterApp.app.getSystemService(LocaleManager::class.java).systemLocales[0] ?: Locale.getDefault()

/** Countries that measure temperatures in Fahrenheit. */
private val FAHRENHEIT = setOf("US", "BS", "BZ", "KY", "PW", "LR", "MH", "FM", "PR", "GU", "VI", "AS", "MP")

private fun german() = SeewetterApp.app.spoken.language == "de"

/** What a new widget begins with: units and clock as the phone has them. */
fun usualSettings(): WidgetSettings {
    val home = home()
    val warm = home.getUnicodeLocaleType("mu")
    // Unless the clock is set by hand, Android looks at the language of whoever asks; so the phone itself has to ask.
    val phone = SeewetterApp.app.createConfigurationContext(Configuration().apply { setLocale(home) })
    val clock = if (!DateFormat.is24HourFormat(phone)) Clock.ENGLISH else if (german()) Clock.GERMAN else Clock.COLON
    return WidgetSettings(fahrenheit = if (warm != null) warm.startsWith("fahrenh") else !german() && home.country in FAHRENHEIT, preferences = Preferences(look = Look(clock = clock)))
}

/** "22 Uhr" makes sense in German only; whoever changes the language of the phone gets the clock of the phone. */
fun Clock.spoken(): Clock = if (this == Clock.GERMAN && !german()) usualSettings().preferences.look.clock else this

/** The ways to write the time that make sense here. */
fun clocks(): List<Pair<Clock, String>> = Clock.entries.filter { it != Clock.GERMAN || german() }.map { it to it.label(22) }

/** A date with the given parts, in the order and with the signs of the language. */
fun shaped(parts: String, day: LocalDate): String = Locale.getDefault().let { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(it, parts), it).format(day) }

/** "40 %" or "40%", as the language writes it. */
fun inPercent(value: Int): String = java.text.NumberFormat.getPercentInstance(SeewetterApp.app.spoken).format(value / 100.0)

/** The time of [at], and the day unless it is today. */
fun dated(at: Instant, clock: Clock): String {
    val here = at.atZone(ZoneId.systemDefault())
    val time = clock.exact(here.toLocalTime())
    return if (here.toLocalDate() == LocalDate.now()) time else shaped("dMMM", here.toLocalDate()) + ", " + time
}

private fun app.seewetter.scene.Word.id(): Int = when (this) {
    app.seewetter.scene.Word.NOW -> R.string.word_now
    app.seewetter.scene.Word.FEELS -> R.string.word_feels
    app.seewetter.scene.Word.FROM -> R.string.word_from
    app.seewetter.scene.Word.UNTIL -> R.string.word_until
    app.seewetter.scene.Word.LITRE -> R.string.word_litre
    app.seewetter.scene.Word.LITRES -> R.string.word_litres
    app.seewetter.scene.Word.INCH -> R.string.word_inch
    app.seewetter.scene.Word.THUNDERSTORM -> R.string.word_thunderstorm
    app.seewetter.scene.Word.BLIZZARD -> R.string.word_blizzard
    app.seewetter.scene.Word.HEAVY_SNOW -> R.string.word_heavy_snow
    app.seewetter.scene.Word.SNOWFALL -> R.string.word_snowfall
    app.seewetter.scene.Word.SLEET -> R.string.word_sleet
    app.seewetter.scene.Word.LIGHT_SNOW -> R.string.word_light_snow
    app.seewetter.scene.Word.STORM_AND_RAIN -> R.string.word_storm_and_rain
    app.seewetter.scene.Word.SHOWERS -> R.string.word_showers
    app.seewetter.scene.Word.HEAVY_RAIN -> R.string.word_heavy_rain
    app.seewetter.scene.Word.RAIN -> R.string.word_rain
    app.seewetter.scene.Word.LIGHT_RAIN -> R.string.word_light_rain
    app.seewetter.scene.Word.DRIZZLE -> R.string.word_drizzle
    app.seewetter.scene.Word.STORM -> R.string.word_storm
    app.seewetter.scene.Word.FOG -> R.string.word_fog
    app.seewetter.scene.Word.SUNRISE -> R.string.word_sunrise
    app.seewetter.scene.Word.SUNSET -> R.string.word_sunset
    app.seewetter.scene.Word.HAZE -> R.string.word_haze
    app.seewetter.scene.Word.OVERCAST -> R.string.word_overcast
    app.seewetter.scene.Word.WINDY -> R.string.word_windy
    app.seewetter.scene.Word.CLOUDY -> R.string.word_cloudy
    app.seewetter.scene.Word.CLEAR -> R.string.word_clear
    app.seewetter.scene.Word.CLEAR_NIGHT -> R.string.word_clear_night
    app.seewetter.scene.Word.FAIR -> R.string.word_fair
    app.seewetter.scene.Word.SUNNY -> R.string.word_sunny
    app.seewetter.scene.Word.NEW_YEAR -> R.string.word_new_year
    app.seewetter.scene.Word.HALLOWEEN -> R.string.word_halloween
    app.seewetter.scene.Word.SAINT_NICHOLAS -> R.string.word_saint_nicholas
    app.seewetter.scene.Word.CHRISTMAS_EVE -> R.string.word_christmas_eve
    app.seewetter.scene.Word.CHRISTMAS -> R.string.word_christmas
    app.seewetter.scene.Word.NEW_YEARS_EVE -> R.string.word_new_years_eve
    app.seewetter.scene.Word.EASTER -> R.string.word_easter
    app.seewetter.scene.Word.SOME_RAIN -> R.string.word_some_rain
    app.seewetter.scene.Word.SOME_SNOW -> R.string.word_some_snow
    app.seewetter.scene.Word.SNOW -> R.string.word_snow
    app.seewetter.scene.Word.RAIN_AND_THUNDER -> R.string.word_rain_and_thunder
    app.seewetter.scene.Word.IN_RAIN -> R.string.word_in_rain
    app.seewetter.scene.Word.IN_SHOWERS -> R.string.word_in_showers
    app.seewetter.scene.Word.IN_THUNDERSTORM -> R.string.word_in_thunderstorm
    app.seewetter.scene.Word.IN_SOME_RAIN -> R.string.word_in_some_rain
    app.seewetter.scene.Word.IN_SOME_SNOW -> R.string.word_in_some_snow
    app.seewetter.scene.Word.IN_SNOW -> R.string.word_in_snow
    app.seewetter.scene.Word.IN_RAIN_AND_THUNDER -> R.string.word_in_rain_and_thunder
    app.seewetter.scene.Word.DRY_TODAY -> R.string.word_dry_today
    app.seewetter.scene.Word.DRY_TILL_MORNING -> R.string.word_dry_till_morning
    app.seewetter.scene.Word.DRY_ALL_DAY -> R.string.word_dry_all_day
    app.seewetter.scene.Word.BUT_GUSTS -> R.string.word_but_gusts
    app.seewetter.scene.Word.WET_AT_NIGHT -> R.string.word_wet_at_night
    app.seewetter.scene.Word.INTO_NIGHT -> R.string.word_into_night
    app.seewetter.scene.Word.NO_END -> R.string.word_no_end
    app.seewetter.scene.Word.WET_ALL_DAY -> R.string.word_wet_all_day
    app.seewetter.scene.Word.ENDS -> R.string.word_ends
    app.seewetter.scene.Word.PAUSES -> R.string.word_pauses
    app.seewetter.scene.Word.ON_AND_OFF -> R.string.word_on_and_off
    app.seewetter.scene.Word.BEGINS -> R.string.word_begins
    app.seewetter.scene.Word.LASTS -> R.string.word_lasts
    app.seewetter.scene.Word.NORTH -> R.string.word_north
    app.seewetter.scene.Word.NORTHEAST -> R.string.word_northeast
    app.seewetter.scene.Word.EAST -> R.string.word_east
    app.seewetter.scene.Word.SOUTHEAST -> R.string.word_southeast
    app.seewetter.scene.Word.SOUTH -> R.string.word_south
    app.seewetter.scene.Word.SOUTHWEST -> R.string.word_southwest
    app.seewetter.scene.Word.WEST -> R.string.word_west
    app.seewetter.scene.Word.NORTHWEST -> R.string.word_northwest
}
