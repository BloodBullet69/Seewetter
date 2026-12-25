package app.seewetter.scene

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Languages that are written from right to left. */
class LeftwardTest {
    @AfterTest
    fun `leave it as it was`() { Tongue.leftward = false; Tongue.halves = "am" to "pm"; Tongue.rain = RainUnit.LITRES }

    private val views = listOf(View.Whole, View.fitting(1300, 1360, 3), View.fitting(800, 800, 3))

    private fun card(info: RainInfo, strip: Strip) = Card(
        SceneState(18.5f, preferences = Preferences(look = Look(strip = strip, period = Period.HALF, rainInfo = info))), "Ort", "Regen", 1,
        List(12) { HourValue(it - 3f, it in 2..6, litres = if (it in 2..6) 0.4f * it else 0f) }, 18, first = 19, current = HourValue(1f, false),
        // The marks that keep a number together take no room.
        measure = { text, size -> text.count { it !in "\u2068\u2069" } * size * 0.53f },
    )

    @Test
    fun `the coming hours run from right to left and nothing else changes`() {
        for (view in views) for (info in RainInfo.entries) for (strip in listOf(Strip.HOURLY, Strip.entries.first())) {
            fun drawn(): Triple<ByteArray, List<CardText>, Map<Area, Areas.Field>> = card(info, strip).let { card -> Triple(Levels(view).also { HourBars.draw(it, card) }.data, card.texts(view), Areas.of(card, view)) }
            Tongue.leftward = false
            val (picture, texts, areas) = drawn()
            Tongue.leftward = true
            val (turned, written, places) = drawn()
            assertContentEquals(picture, Levels(view, turned).also { it.turn() }.data)
            val (sky, below) = texts.partition { it.baseline < SHORE }
            assertEquals(sky.map { it.text to it.x }, written.filter { it.baseline < SHORE }.map { it.text to it.x })
            val other = written.filter { it.baseline >= SHORE }
            assertEquals(below.size, other.size)
            for ((a, b) in below.zip(other)) {
                assertEquals(view.mirrored(a.x), b.x, 0.01f); assertEquals(a.baseline, b.baseline)
                assertEquals(a.align == Align.CENTER, b.align == Align.CENTER)
            }
            for (area in listOf(Area.STRIP, Area.RAIN)) areas[area]?.let { assertEquals(it.right - it.left, places.getValue(area).let { p -> p.right - p.left }, 4f) }
        }
    }

    @Test
    fun `numbers stay with their units`() {
        Tongue.leftward = true; Tongue.halves = "ص" to "م"; Tongue.rain = RainUnit.MILLIMETRES
        assertEquals("\u206836 km/h\u2069", Tongue.speed(36f)); assertEquals("\u20682,5 mm\u2069", Tongue.measured("2,5", false))
        assertEquals("6 ص", Clock.ENGLISH.label(6)); assertEquals("5:02 م", Clock.ENGLISH.exact(java.time.LocalTime.of(17, 2)))
        assertTrue(CardText("3 من 5", 0f, 0f, 8f, 3).drawn.startsWith("\u200F")); assertEquals("21°", CardText("21°", 0f, 0f, 8f, 3).drawn)
    }
}
