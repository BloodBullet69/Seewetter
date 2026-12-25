package app.seewetter.scene

/** A finished picture: one level (0..3) per pixel plus the four colours to show it with. */
class ScenePicture(val levels: Levels, val palette: Palette) {
    fun argb(): IntArray = IntArray(levels.data.size) { palette[levels.data[it].toInt()] }
}

/**
 * Which moving things a picture contains. The widget shows [falling] rain and snow and its [guests] as layers of
 * their own; with [loops] everything else repeats after [Loop.TICKS]. Pictures of one scene that differ only in their
 * tick may share a [backdrop].
 */
internal class Staging(
    val falling: Boolean = true, val guests: Boolean = true, val loops: Boolean = false, val backdrop: Backdrop? = null,
    /** Only in a live lake: what moves on, who is about, and what need not be worked out again. */
    val motion: Motion? = null, val pace: Pace? = null, val visits: Visits? = null, val memory: Memory? = null,
)

/**
 * Sky, mountain and forest as they have been painted before. In a loop nothing of them moves but the twinkling of the
 * stars, and they are more than half of the work.
 */
internal class Backdrop {
    /** All tones, and those of the sky before anything stood in front of it. */
    class Sheet(val tones: FloatArray, val plain: FloatArray)

    private val sheets = mutableMapOf<Int, Sheet>()

    fun sheet(twinkle: Int, paint: () -> Sheet): Sheet = sheets.getOrPut(twinkle, paint)
}

/** Rhythm of the picture. */
object Loop {
    /** Length of one loop of water, smoke and stars. */
    const val TICKS = 40

    /** Duration of one tick: twice the 100 ms in which One UI draws at most, so that every step lasts equally long. */
    const val TICK_MILLIS = 200

    const val TICKS_PER_HOUR = 3_600_000 / TICK_MILLIS

    internal fun angle(tick: Int, rounds: Int, period: Int = TICKS): Float = Math.floorMod(tick, period) * rounds * 2f * Math.PI.toFloat() / period
}

object SceneRenderer {
    internal fun tones(state: SceneState, view: View, staging: Staging, sky: ((BooleanArray) -> Unit)? = null): ToneMap {
        val light = state.light()
        val map = ToneMap(view)
        val discs = state.discs()
        val details = Details(map, state, light, discs, staging)
        val weather = WeatherLayers(map, state, details, staging)
        Landscape(map, state, light, discs, details, staging, onLake = weather::rings).let { it.paint(); sky?.invoke(it.openSky) }
        weather.paint()
        return map
    }

    /** Without ice the lake stays open whatever the frost. */
    internal fun SceneState.respected(): SceneState = if (preferences.shows(Feature.ICE)) this else copy(ice = 0f)

    fun landscape(state: SceneState, view: View = View.Whole): ScenePicture = state.respected().let { ScenePicture(tones(it, view, Staging()).levels(), it.light().palette) }

    /** Landscape plus digits, bars and marker. Place, condition and hours are [Card.texts], set in a real typeface. */
    fun card(card: Card, view: View = View.Whole): ScenePicture {
        val scene = card.scene.copy(quiet = card.quiet(view))
        val picture = landscape(scene, view)
        val writing = Writing(card, view, picture.palette, Levels(view, picture.levels.data.copyOf()), scene.discs())
        writing.calm(picture.levels)
        HourBars.draw(picture.levels, card)
        if (card.temperature != null) PixelDigits.draw(picture.levels, card.previous ?: card.temperature, card.temperature, card.roll, card.scene.preferences.look.digits)
        writing.draw(picture.levels)
        return picture
    }
}
