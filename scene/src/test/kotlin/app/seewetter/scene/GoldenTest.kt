package app.seewetter.scene

import java.time.LocalDate
import java.util.zip.CRC32
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pictures of the widget stay what they are, pixel for pixel, whatever is done for speed or for the live lake. The
 * checksums in golden.txt come from version 1.7, all but those of the desktop, which no widget shows; `main` prints them
 * anew, and with a number as argument those of many more random moments, to hold two builds against each other.
 */
class GoldenTest {
    @Test
    fun `pictures are those of version 1_7`() {
        val known = checkNotNull(javaClass.getResource("/golden.txt")).readText().trim().lines().map { it.trim() }
        val now = all(PICTURES, LIVING, WIDE)
        assertEquals(known.size, now.size)
        for (i in known.indices) assertEquals(known[i], now[i])
    }

    companion object {
        const val PICTURES = 160
        const val LIVING = 10
        const val WIDE = 18

        private val views = listOf(View.Whole, View.desktop(512, 288, true), View.fitting(1300, 1360, 3), View.fitting(800, 800, 3), View.fitting(1400, 600, 4), View.fitting(500, 900, 3))

        /** The widest widgets that tablets and foldables have room for. */
        private val widest = listOf(View.fitting(2960, 600, 2), View.fitting(2200, 1000, 3), View.fitting(1800, 500, 2))
        private val weathers = listOf(Weather.Clear, Weather.Partly, Weather.Shower, Weather.Overcast, Weather.Fog, Weather.Drizzle, Weather.LightRain, Weather.HeavyRain, Weather.LightSnow, Weather.Snow, Weather.HeavySnow, Weather.Thunder)

        private fun state(nr: Int): SceneState = Random(nr).run {
            val length = 4f + nextFloat() * 14f
            val noon = 12.2f + nextFloat()
            val weather = weathers.random(this).let { if (nextFloat() < 0.4f) it.towards(weathers.random(this), nextFloat()) else it }
            val date = when (nr % 16) { 3 -> LocalDate.of(2026, 12, 24); 7 -> LocalDate.of(2027, 1, 1); 11 -> LocalDate.of(2026, 10, 31); else -> LocalDate.of(2026, 1, 1).plusDays(nextLong(700)) }
            SceneState(
                hour = if (nr % 16 == 7) nextFloat() * 0.6f else if (nr % 3 == 0) noon + (if (nextBoolean()) 1 else -1) * length / 2 + nextFloat() * 2f - 1f else nextFloat() * 24f,
                sunrise = noon - length / 2, sunset = noon + length / 2, weather = weather, moonPhase = nextFloat(), tick = nextInt(18000), flash = weather.thunder > 0.3f && nextBoolean(),
                temperature = nextFloat() * 42f - 12f, wind = nextFloat() * 2f - 1f, date = date,
                snowCover = if (nextFloat() < 0.25f) nextFloat() else 0f, ice = if (nextFloat() < 0.25f) nextFloat() else 0f,
                preferences = Preferences(Frequency(nextInt(101)), if (nextFloat() < 0.2f) Feature.entries.shuffled(this).take(4).toSet() else emptySet()),
            )
        }

        private fun CRC32.add(levels: Levels) = levels.view.run { update("$left $top $width $height".toByteArray()); update(levels.data) }

        fun picture(nr: Int): String = "picture $nr " + sum(state(nr), views[nr % views.size], nr % 5 == 4)

        private fun wide(nr: Int): String = "wide $nr " + sum(state(nr + 7000), widest[nr % widest.size], nr % 5 == 4)

        private fun sum(state: SceneState, view: View, card: Boolean): String {
            val crc = CRC32()
            val palette = if (card) SceneRenderer.card(card(state), view).let { crc.add(it.levels); it.palette } else SceneRenderer.landscape(state, view).let { crc.add(it.levels); it.palette }
            for (i in 0..3) crc.update(palette[i].toString().toByteArray())
            return crc.value.toString(16)
        }

        private fun all(pictures: Int, living: Int, wide: Int): List<String> {
            fun each(count: Int, tell: (Int) -> String) = (0 until count).toList().parallelStream().map { tell(it) }.toList()
            return each(pictures, ::picture) + each(living, ::living) + each(wide, ::wide)
        }

        private fun card(state: SceneState) = Card(state, "Ort", "Wetter", Math.round(state.temperature), List(24) { HourValue(it.toFloat(), it % 5 == 0) }, state.hour.toInt() % 24)

        fun living(nr: Int): String {
            val living = LivingPicture.of(card(state(nr + 5000)), views[(nr % 6).let { if (it == 1) 0 else it }])
            val crc = CRC32()
            crc.add(living.base); crc.add(living.front)
            for (p in living.parts) { crc.update("${p.name} ${p.step} ${p.start} ${p.every} ${p.length} ${p.speedX} ${p.speedY}".toByteArray()); p.frames.forEach { crc.add(it) } }
            for (f in living.falling) { crc.update("${f.speedX} ${f.speedY} ${f.sway}".toByteArray()); crc.add(f.tile) }
            return "living $nr ${crc.value.toString(16)}"
        }

        @JvmStatic
        fun main(args: Array<String>) {
            val many = args.firstOrNull()?.toInt()
            all(many ?: PICTURES, many?.div(40) ?: LIVING, many?.div(100) ?: WIDE).forEach(::println)
        }
    }
}
