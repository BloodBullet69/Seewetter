package app.seewetter.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LakesideTest {
    private fun card(hour: Float, weather: Weather = Weather.Partly, temperature: Int = -12) = Card(
        SceneState(hour, weather = weather, preferences = Preferences(look = Lakeside.look(Look()))), "Mittwoch, 30. Dezember", "Regen und Gewitter, 12 L", temperature, List(24) { HourValue(0f, false) }, hour.toInt(), range = -12..-3,
    )

    @Test
    fun `below the bank there is nothing but dark meadow and a few flowers`() {
        for ((columns, above) in listOf(288 to 287, 360 to 330, 390 to 150)) for (weather in listOf(Weather.Clear, Weather.HeavyRain, Weather.Fog)) {
            val view = Lakeside.view(columns, above)
            val lake = Lakeside.of(card(13f, weather), view, true)
            val lit = (Lakeside.BANK..view.bottom).sumOf { y -> (view.left..view.right).count { lake.picture.base[it, y] > 0 } }
            assertTrue(lit < columns * (view.bottom - Lakeside.BANK) / 25, "$columns x $above: $lit")
        }
    }

    @Test
    fun `the number is a layer of its own and leaves the writing alone`() {
        val view = Lakeside.view(288, 287)
        for (still in listOf(true, false)) {
            val lake = Lakeside.of(card(13f), view, still)
            val digits = lake.digits()
            val columns = (view.left..view.right).filter { x -> (digits.view.top..digits.view.bottom).any { digits[x, it] != Levels.CLEAR } }
            // Rolling ends where it stands still, and is something else on the way there.
            assertEquals(digits.data.toList(), lake.digits(7, 1f).data.toList())
            assertTrue(digits.data.toList() != lake.digits(7, 0.5f).data.toList())
            assertTrue(columns.isNotEmpty() && lake.picture.texts.size == 3)
            for (text in lake.picture.texts) assertTrue(text.left() + text.text.length * text.size * 0.53f <= columns.first() + 1, text.text)
            // Without the number, the lake is the same whatever it says.
            assertEquals(lake.picture.base.data.toList(), Lakeside.of(card(13f, temperature = -15), view, still).picture.base.data.toList())
        }
    }
}
