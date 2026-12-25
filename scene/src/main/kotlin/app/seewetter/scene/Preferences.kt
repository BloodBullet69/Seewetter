package app.seewetter.scene

import kotlin.math.pow

/** Things in the picture that can be switched off one by one. Weather itself always shows. */
enum class Feature {
    BIRDS, DUCKS, HERON, FISH, DEER, OWL, CAT, BATS, BUTTERFLIES, FIREFLIES, GEESE,
    BALLOON, AIRCRAFT, SHOOTING_STARS, CONSTELLATIONS, RAINBOW,
    SMOKE, WINDOW_LIGHTS, LAUNDRY, SNOWMAN, SEASONS, ICE,
    FESTIVE, HOLIDAY_NAMES,
}

/**
 * How often animals and other rare sights turn up, in percent. Every twenty percent more than double it: at 40 the lake
 * is calm most of the time, at 100 hardly ever.
 */
@JvmInline
value class Frequency(val percent: Int) {
    internal val factor: Float get() = when {
        percent > 100 -> 40f
        percent >= 20 -> 2.2f.pow((percent - 40) / 20f)
        else -> 2.2f.pow(-1) * percent.coerceAtLeast(0) / 20f
    }

    companion object {
        val NEVER = Frequency(0)
        val RARE = Frequency(20)
        val NORMAL = Frequency(40)
        val OFTEN = Frequency(60)

        /** Only for the tour, where whatever may be there is there. */
        val ALWAYS = Frequency(1000)

        /** A number, or one of the four words of versions before 1.7. */
        fun of(stored: String?): Frequency? = when (stored) {
            "NEVER" -> NEVER
            "RARE" -> RARE
            "NORMAL" -> NORMAL
            "OFTEN" -> OFTEN
            else -> stored?.toIntOrNull()?.let { Frequency(it.coerceIn(0, 100)) }
        }
    }
}

enum class DigitSize { LARGE, SMALL, NONE }

/** The hours at the bottom: bars alone, bars with a temperature every few hours, or one for every hour. */
enum class Strip { NONE, SIMPLE, DETAILED, HOURLY }

/** What a strip with temperatures covers: the next twelve or twenty hours, or this day from midnight to midnight. */
enum class Period(val hours: Int) { HALF(12), AHEAD(20), DAY(0) }

/** Size of the temperatures at the bars, and the room they keep to each other when every hour has one. */
enum class NumberSize(internal val size: Float, internal val gap: Float) { TINY(5.8f, 4.2f), SMALL(6.8f, 3.2f), MEDIUM(7.8f, 2.1f), LARGE(9.4f, 1.4f), HUGE(11.4f, 0.9f) }

/**
 * Where signs tell in numbers how much rain, snow or wind is due: wherever there is room, between place and
 * temperature, below the place, or on the meadow above the bars.
 */
enum class SignSpot { NONE, AUTO, MIDDLE, LEFT, BOTTOM }

/** Where the felt temperature stands: as a line below the weather, or under the large number. */
enum class FeltSpot { LEFT, NUMBER }

/** Size of a line of text beside the temperature. */
enum class TextSize(internal val factor: Float) { TINY(0.68f), SMALL(0.82f), NORMAL(1f), LARGE(1.24f), HUGE(1.52f) }

/** How rain and snow show below the hours: not at all, as a thin line or a band from beginning to end, or hanging down, the longer the heavier. */
enum class RainInfo { NONE, LINE, BAND, FULL }

/** How much the rain below the hours stands out. */
enum class RainTone { SOFT, NORMAL }

/** How tall the bars of the hours are. */
enum class BarSize { SMALL, MEDIUM, LARGE }

/** Air between the hours and the rain below them. */
enum class RainGap { NARROW, NORMAL, WIDE }

/** Colour of the amounts below the rain: the brightest of the scene, real white, or as calm as the hours. */
enum class AmountInk { GLOW, WHITE, CALM }

/** How hours are written. */
enum class Clock(val label: (Int) -> String) {
    GERMAN({ "$it Uhr" }), COLON({ "$it:00" }), ENGLISH({ "${(it + 11) % 12 + 1} ${if (it < 12) Tongue.halves.first else Tongue.halves.second}" });

    /** To the minute. */
    fun exact(time: java.time.LocalTime): String = if (this == ENGLISH) "${(time.hour + 11) % 12 + 1}:%02d ".format(java.util.Locale.ROOT, time.minute) + if (time.hour < 12) Tongue.halves.first else Tongue.halves.second else "${time.hour}:%02d".format(java.util.Locale.ROOT, time.minute)
}

/** Colours that follow sun and weather, or one mood for the whole day. */
enum class Mood(val palette: Palette?) {
    AUTO(null), DAWN(Palettes.Dawn), VIOLET(Palettes.GoldenMorning), TEAL(Palettes.Morning), NOON(Palettes.Noon), EVENING(Palettes.Evening), SUNSET(Palettes.Sunset),
    DUSK(Palettes.Dusk), NIGHT(Palettes.Night), RAIN(Palettes.Rain), MOSS(Palettes.Clearing), SNOW(Palettes.Snow), FOG(Palettes.Fog),
}

/** Lightness taken from the darkest colour: meadow, firs and the ground behind the bars. */
enum class Contrast(internal val depth: Float) { SOFT(-0.035f), NORMAL(0f), STRONG(0.055f) }

/** Everything about the writing and the colours that is a matter of taste. */
data class Look(
    val digits: DigitSize = DigitSize.LARGE,
    val range: Boolean = false,
    val place: Boolean = true,
    val condition: Boolean = true,
    val placeSize: TextSize = TextSize.NORMAL,
    val conditionSize: TextSize = TextSize.NORMAL,
    val rangeSize: TextSize = TextSize.NORMAL,
    val feltSize: TextSize = TextSize.NORMAL,
    val signSize: TextSize = TextSize.NORMAL,
    val strip: Strip = Strip.SIMPLE,
    val period: Period = Period.AHEAD,
    val numberSize: NumberSize = NumberSize.MEDIUM,
    val signs: SignSpot = SignSpot.AUTO,
    val signKinds: Set<Sign> = Sign.usual,
    val feltSpot: FeltSpot = FeltSpot.LEFT,
    val rainInfo: RainInfo = RainInfo.NONE,
    val barSize: BarSize = BarSize.MEDIUM,
    val rainGap: RainGap = RainGap.NORMAL,
    val rainTone: RainTone = RainTone.NORMAL,
    val amountSize: TextSize = TextSize.LARGE,
    val amountInk: AmountInk = AmountInk.GLOW,
    /** Half suns below the bars at sunrise and sunset. */
    val sunMarks: Boolean = false,
    val clock: Clock = Clock.GERMAN,
    val mood: Mood = Mood.AUTO,
    val contrast: Contrast = Contrast.NORMAL,
) {
    val bars: Boolean get() = strip != Strip.NONE

    val numbers: Boolean get() = strip == Strip.DETAILED || strip == Strip.HOURLY

    /** Hours to look ahead; 0 shows the day. Only with numbers does it help to look beyond midnight. */
    val ahead: Int get() = if (numbers) period.hours else 0
}

data class Preferences(val frequency: Frequency = Frequency.NORMAL, val hidden: Set<Feature> = emptySet(), val look: Look = Look()) {
    fun shows(feature: Feature) = feature !in hidden
}
