package app.seewetter

import android.content.Context
import android.graphics.Typeface
import app.seewetter.scene.AmountInk
import app.seewetter.scene.BarSize
import app.seewetter.scene.Clock
import app.seewetter.scene.Contrast
import app.seewetter.scene.DigitSize
import app.seewetter.scene.Feature
import app.seewetter.scene.FeltSpot
import app.seewetter.scene.Frequency
import app.seewetter.scene.Look
import app.seewetter.scene.Mood
import app.seewetter.scene.NumberSize
import app.seewetter.scene.Period
import app.seewetter.scene.Preferences
import app.seewetter.scene.RainGap
import app.seewetter.scene.RainInfo
import app.seewetter.scene.RainTone
import app.seewetter.scene.Sign
import app.seewetter.scene.SignSpot
import app.seewetter.scene.Strip
import app.seewetter.scene.TextSize
import app.seewetter.weather.Forecast
import app.seewetter.weather.OpenMeteo
import app.seewetter.weather.Place
import app.seewetter.weather.Source
import java.io.File
import java.time.Instant
import app.seewetter.scene.RainUnit
import app.seewetter.scene.SnowUnit
import app.seewetter.scene.WindUnit

enum class Lettering(val typeface: Typeface) { PLAIN(Typeface.DEFAULT), BOLD(Typeface.DEFAULT_BOLD), SERIF(Typeface.SERIF), TYPEWRITER(Typeface.MONOSPACE) }

/**
 * What one widget shows. [follow] means that [place] is only where the phone was last seen; [title] is a name of
 * one's own that replaces the place in the picture.
 */
data class WidgetSettings(
    val place: Place? = null,
    val follow: Boolean = false,
    val title: String = "",
    val moving: Boolean = true,
    val felt: Boolean = false,
    val fahrenheit: Boolean = false,
    val lettering: Lettering = Lettering.PLAIN,
    val opensOnTap: Boolean = true,
    val preferences: Preferences = Preferences(),
)

/** How often the weather is fetched while nobody opens the app. */
enum class Rhythm(val minutes: Long) { HALF_HOUR(30), HOUR(60), THREE_HOURS(180), SIX_HOURS(360) }

/** Settings and the last forecasts, all on the phone. */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun settings(id: Int): WidgetSettings {
        fun text(key: String) = prefs.getString("$id.$key", null)
        fun flag(key: String, otherwise: Boolean) = prefs.getBoolean("$id.$key", otherwise)
        fun <E : Enum<E>> choice(key: String, all: List<E>, otherwise: E) = text(key).let { name -> all.firstOrNull { it.name == name } ?: otherwise }
        val usual = usualSettings()
        val look = usual.preferences.look
        val latitude = text("latitude")?.toDoubleOrNull()
        val longitude = text("longitude")?.toDoubleOrNull()
        return WidgetSettings(
            place = if (latitude != null && longitude != null) Place(text("name").orEmpty(), text("region").orEmpty(), latitude, longitude) else null,
            follow = flag("follow", usual.follow),
            title = text("title").orEmpty(),
            moving = flag("moving", usual.moving),
            felt = flag("felt", usual.felt),
            fahrenheit = flag("fahrenheit", usual.fahrenheit),
            lettering = choice("lettering", Lettering.entries, usual.lettering),
            opensOnTap = flag("opensOnTap", usual.opensOnTap),
            preferences = Preferences(
                Frequency.of(text("frequency")) ?: usual.preferences.frequency,
                prefs.getStringSet("$id.hidden", null).orEmpty().mapNotNull { name -> Feature.entries.firstOrNull { it.name == name } }.toSet(),
                Look(
                    choice("digits", DigitSize.entries, look.digits), flag("range", look.range), flag("showPlace", look.place), flag("showCondition", look.condition),
                    choice("placeSize", TextSize.entries, look.placeSize), choice("conditionSize", TextSize.entries, look.conditionSize), choice("rangeSize", TextSize.entries, look.rangeSize), choice("feltSize", TextSize.entries, look.feltSize), choice("signSize", TextSize.entries, look.signSize),
                    // Version 1.0 knew only bars or no bars.
                    choice("strip", Strip.entries, if (flag("bars", true)) look.strip else Strip.NONE), choice("period", Period.entries, look.period), choice("numberSize", NumberSize.entries, look.numberSize),
                    choice("signs", SignSpot.entries, look.signs), prefs.getStringSet("$id.signKinds", null)?.mapNotNull { name -> Sign.entries.firstOrNull { it.name == name } }?.toSet() ?: look.signKinds, choice("feltSpot", FeltSpot.entries, look.feltSpot), choice("rainInfo", RainInfo.entries, if (flag("amounts", false)) RainInfo.FULL else look.rainInfo), sunMarks = flag("sunMarks", look.sunMarks),
                    barSize = choice("barSize", BarSize.entries, look.barSize), rainGap = choice("rainGap", RainGap.entries, look.rainGap), rainTone = choice("rainTone", RainTone.entries, look.rainTone), amountSize = choice("amountSize", TextSize.entries, look.amountSize), amountInk = choice("amountInk", AmountInk.entries, look.amountInk),
                    clock = choice("clock", Clock.entries, look.clock).spoken(), mood = choice("mood", Mood.entries, look.mood), contrast = choice("contrast", Contrast.entries, look.contrast),
                ),
            ),
        )
    }

    private fun save(id: Int, settings: WidgetSettings, before: WidgetSettings) = prefs.edit().run {
        putString("$id.name", settings.place?.name)
        putString("$id.region", settings.place?.region)
        putString("$id.latitude", settings.place?.latitude?.toString())
        putString("$id.longitude", settings.place?.longitude?.toString())
        putBoolean("$id.follow", settings.follow)
        putBoolean("$id.moving", settings.moving)
        putString("$id.title", settings.title)
        putBoolean("$id.felt", settings.felt)
        putBoolean("$id.fahrenheit", settings.fahrenheit)
        putString("$id.lettering", settings.lettering.name)
        putBoolean("$id.opensOnTap", settings.opensOnTap)
        settings.preferences.look.let { look ->
            putString("$id.digits", look.digits.name)
            putBoolean("$id.range", look.range)
            putBoolean("$id.showPlace", look.place)
            putBoolean("$id.showCondition", look.condition)
            putString("$id.placeSize", look.placeSize.name)
            putString("$id.conditionSize", look.conditionSize.name)
            putString("$id.rangeSize", look.rangeSize.name)
            putString("$id.feltSize", look.feltSize.name)
            putString("$id.signSize", look.signSize.name)
            putString("$id.strip", look.strip.name)
            putString("$id.period", look.period.name)
            putString("$id.numberSize", look.numberSize.name)
            putString("$id.signs", look.signs.name)
            putStringSet("$id.signKinds", look.signKinds.map { it.name }.toSet())
            putString("$id.feltSpot", look.feltSpot.name)
            putString("$id.rainInfo", look.rainInfo.name)
            putBoolean("$id.sunMarks", look.sunMarks)
            putString("$id.barSize", look.barSize.name)
            putString("$id.rainGap", look.rainGap.name)
            putString("$id.rainTone", look.rainTone.name)
            putString("$id.amountSize", look.amountSize.name)
            putString("$id.amountInk", look.amountInk.name)
            // Read in another language, "22 Uhr" is shown as something else; that alone must not change what is stored.
            if (look.clock != before.preferences.look.clock || !prefs.contains("$id.clock")) putString("$id.clock", look.clock.name)
            putString("$id.mood", look.mood.name)
            putString("$id.contrast", look.contrast.name)
        }
        putString("$id.frequency", "${settings.preferences.frequency.percent}")
        putStringSet("$id.hidden", settings.preferences.hidden.map { it.name }.toSet())
        apply()
    }

    /** Reads, changes and saves in one go, since the worker may move a widget at any moment. */
    fun change(id: Int, change: (WidgetSettings) -> WidgetSettings): Pair<WidgetSettings, WidgetSettings> = synchronized(LOCK) {
        val before = settings(id)
        val after = change(before)
        if (after != before) save(id, after, before)
        before to after
    }

    /** Whether a new widget still has questions to answer. */
    fun guiding(id: Int): Boolean = prefs.getBoolean("$id.guiding", false)

    fun guide(id: Int, on: Boolean) = prefs.edit().putBoolean("$id.guiding", on).apply()

    /** Only the place, because the settings page may be changing the rest at the same time. */
    fun moveTo(id: Int, place: Place): Unit = synchronized(LOCK) {
        if (!prefs.getBoolean("$id.follow", false)) return
        prefs.edit().putString("$id.name", place.name).putString("$id.region", place.region).putString("$id.latitude", place.latitude.toString()).putString("$id.longitude", place.longitude.toString()).apply()
    }

    /** Why the widget could not be drawn last time, or null when it could. */
    fun failure(id: Int): String? = prefs.getString("$id.failure", null)

    /** The first reason stays until a picture succeeds: what fails after it is often only a consequence. */
    fun failed(id: Int, why: String) { if (failure(id) == null) prefs.edit().putString("$id.failure", why).apply() }

    /** Whether the launcher has been given a picture since it last lost all of them, see [begin]. */
    fun everDrawn(id: Int): Boolean = prefs.getBoolean("$id.drawn", false)

    fun drawn(id: Int) {
        if (!everDrawn(id) || failure(id) != null) prefs.edit().putBoolean("$id.drawn", true).remove("$id.failure").apply()
    }

    fun begin(id: Int) = prefs.edit().remove("$id.drawn").remove("$id.failure").apply()

    fun forget(id: Int) = prefs.edit().run {
        prefs.all.keys.filter { it.startsWith("$id.") }.forEach { remove(it) }
        apply()
    }

    /** Where the weather comes from and how often: the same for all widgets, since they share what is fetched. */
    var source: Source
        get() = prefs.getString("source", null).let { name -> Source.entries.firstOrNull { it.name == name } ?: Source.AUTO }
        set(new) = prefs.edit().putString("source", new.name).apply()

    /** The tour of the lake begins by itself only once. */
    var toured: Boolean
        get() = prefs.getBoolean("toured", false)
        set(on) = prefs.edit().putBoolean("toured", on).apply()

    /** Units for all widgets; null as long as nobody has chosen any. */
    var rain: RainUnit?
        get() = prefs.getString("rain", null)?.let { name -> RainUnit.entries.firstOrNull { it.name == name } }
        set(new) = prefs.edit().putString("rain", new?.name).apply()
    var snow: SnowUnit?
        get() = prefs.getString("snow", null)?.let { name -> SnowUnit.entries.firstOrNull { it.name == name } }
        set(new) = prefs.edit().putString("snow", new?.name).apply()
    var wind: WindUnit?
        get() = prefs.getString("wind", null)?.let { name -> WindUnit.entries.firstOrNull { it.name == name } }
        set(new) = prefs.edit().putString("wind", new?.name).apply()

    var rhythm: Rhythm
        get() = prefs.getString("rhythm", null).let { name -> Rhythm.entries.firstOrNull { it.name == name } ?: Rhythm.HOUR }
        set(new) = prefs.edit().putString("rhythm", new.name).apply()

    private fun file(place: Place, source: Source = this.source) =
        File(context.filesDir, "forecast_%.2f_%.2f%s.json".format(java.util.Locale.ROOT, place.latitude, place.longitude, if (source == Source.AUTO) "" else "_" + source.name.lowercase()))

    /** When the weather of the chosen source was fetched for this place, or null when it never was. */
    fun fetched(place: Place): Instant? = file(place).lastModified().takeIf { it > 0 }?.let(Instant::ofEpochMilli)

    /** The stored forecast, or null when there is none or it cannot be read any more. Until the chosen source has answered, that of another one has to do. */
    fun forecast(place: Place): Forecast? = (listOf(file(place)) + Source.entries.map { file(place, it) }.sortedByDescending { it.lastModified() }).filter { it.exists() }.firstNotNullOfOrNull { f ->
        runCatching { OpenMeteo.parse(f.readText(), Instant.ofEpochMilli(f.lastModified())) }.getOrNull()
    }

    /** Written beside and then renamed, so that a widget never reads half a file. */
    fun saveForecast(place: Place, source: Source, answer: String) = save(file(place, source), answer)

    private fun save(file: File, answer: String) {
        val half = File.createTempFile("incoming", null, context.filesDir)
        half.writeText(answer)
        check(half.renameTo(file)) { "could not store the forecast" }
    }

    /** The two weeks of the weather page. The widgets never read them, for they are five times as long. */
    private fun outlookFile(place: Place, source: Source = this.source) = File(context.filesDir, "outlook_" + file(place, source).name)

    fun saveOutlook(place: Place, source: Source, answer: String) = save(outlookFile(place, source), answer)

    fun outlook(place: Place): Forecast? = outlookFile(place).takeIf { it.exists() }?.let { f -> runCatching { OpenMeteo.parse(f.readText(), Instant.ofEpochMilli(f.lastModified())) }.getOrNull() }

    /** Removes forecasts of places that no widget shows any more, and of other sources once the chosen one has answered. */
    fun tidy(places: Collection<Place>) {
        val wanted = places.flatMap { place -> file(place).let { if (it.exists()) listOf(it) else Source.entries.map { other -> file(place, other) } } }.map { it.name }
        context.filesDir.listFiles { f -> (f.name.startsWith("forecast") && f.name !in wanted || f.name.startsWith("outlook_") && f.name.removePrefix("outlook_") !in wanted || f.name.startsWith("incoming")) && f.lastModified() < System.currentTimeMillis() - 60_000 }?.forEach { it.delete() }
    }

    private companion object {
        /** Shared by all, since a store is made wherever one is needed. */
        val LOCK = Any()
    }
}
