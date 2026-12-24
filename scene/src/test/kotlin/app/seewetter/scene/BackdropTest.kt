package app.seewetter.scene

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class BackdropTest {
    /** Painting sky and mountain once instead of for every frame is quicker and nothing else: no pixel may differ. */
    @Test
    fun `a shared backdrop changes no pixel`() {
        val weathers = with(Weather.Companion) { listOf(Clear, Partly, Shower, Overcast, Fog, Drizzle, HeavyRain, Snow, Thunder) }
        val dates = listOf(LocalDate.of(2026, 7, 4), LocalDate.of(2026, 10, 31), LocalDate.of(2026, 12, 24), LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 20))
        val hours = listOf(0.1f, 5.7f, 7.9f, 12.4f, 16.3f, 18.2f, 21.6f)
        val cases = weathers.indices.flatMap { w -> hours.indices.map { h ->
            val i = w * hours.size + h
            SceneState(hours[h], 7.5f, 17.5f, weather = weathers[w], date = dates[i % dates.size], temperature = listOf(24f, 6f, -8f)[i % 3], wind = listOf(-0.8f, 0.05f, 0.5f)[(i / 2) % 3], moonPhase = listOf(0.02f, 0.3f, 0.5f)[(i / 3) % 3], snowCover = if (i % 3 == 2) 0.9f else 0f)
        } }
        cases.parallelStream().forEach { state ->
            val card = Card(state, "Ort", Condition.text(state), Math.round(state.temperature), List(24) { HourValue(it.toFloat(), it % 5 == 0) }, state.hour.toInt())
            val view = if (state.hour > 12f) View.fitting(1284, 1413, 3) else View.fitting(714, 926, 3)
            val (quick, slow) = listOf(true, false).map { LivingPicture.of(card, view, state.hour % 1f, it) }
            assertContentEquals(slow.base.data, quick.base.data, "$state")
            assertContentEquals(slow.front.data, quick.front.data, "$state")
            assertEquals(slow.parts.map { it.name }, quick.parts.map { it.name }, "$state")
            for ((a, b) in slow.parts.zip(quick.parts)) {
                assertEquals(listOf(a.step, a.start, a.every, a.length, a.frames.size), listOf(b.step, b.start, b.every, b.length, b.frames.size), "$state ${a.name}")
                for ((x, y) in a.frames.zip(b.frames)) assertContentEquals(x.data, y.data, "$state ${a.name}")
            }
        }
    }
}
