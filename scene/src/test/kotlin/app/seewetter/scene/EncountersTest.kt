package app.seewetter.scene

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EncountersTest {
    private val looks = mapOf("default" to Look(), "rain" to Look(strip = Strip.DETAILED, rainInfo = RainInfo.FULL), "no strip" to Look(strip = Strip.NONE))
    private val sizes = mapOf("square" to (257 to 283), "tall" to (257 to 332), "narrow" to (180 to 283))

    /** The owl sits in a fir beyond the right edge of narrow widgets. */
    private val outside = setOf(Feature.OWL to "narrow")

    private fun card(state: SceneState) = Card(state, "Ort am See", Condition.text(state), Math.round(state.temperature), List(24) { HourValue(state.temperature, it % 5 == 0, litres = 3f) }, state.hour.toInt())

    private fun view(size: String, look: Look): View = sizes.getValue(size).let { (w, h) -> View.of(w, h, look.bars, card(SceneState(12f, preferences = Preferences(look = look))).ground(w, h)) }

    private fun everywhere(check: (Feature, String, Look, View) -> Unit) =
        Feature.entries.parallelStream().forEach { feature -> for (size in sizes.keys) for ((name, look) in looks) check(feature, "$feature, $size, $name", look, view(size, look)) }

    /** Pixels that have to be there in every tick from the first second on, or for short moments in the best tick. */
    private fun clear(feature: Feature) = when (feature) {
        Feature.OWL -> 2
        Feature.BUTTERFLIES -> 4
        Feature.BATS, Feature.CAT, Feature.FIREFLIES -> 8
        Feature.FISH, Feature.SHOOTING_STARS, Feature.BIRDS, Feature.GEESE, Feature.LAUNDRY, Feature.CONSTELLATIONS, Feature.FESTIVE -> 15
        Feature.DUCKS, Feature.HERON, Feature.SNOWMAN, Feature.WINDOW_LIGHTS, Feature.AIRCRAFT, Feature.SMOKE -> 30
        Feature.DEER, Feature.BALLOON -> 80
        Feature.RAINBOW, Feature.SEASONS -> 400
        Feature.ICE -> 3000
        Feature.HOLIDAY_NAMES -> 0
    }

    private fun SceneState.without(feature: Feature) = copy(preferences = preferences.copy(hidden = preferences.hidden + feature))

    @Test
    fun `every detail can be met and stands out`() = everywhere { feature, name, look, view ->
        val met = Encounters.with(feature, look, view)
        if (outside.any { (f, size) -> f == feature && ", $size," in name }) return@everywhere assertNull(met, name)
        assertNotNull(met, name)
        assertEquals(look, met.scene.preferences.look, name)
        assertTrue(met.tick in 0..Loop.TICKS_PER_HOUR - 36, "$name begins at ${met.tick}")
        if (feature == Feature.HOLIDAY_NAMES) return@everywhere assertNotEquals(Condition.text(met.scene), Condition.text(met.scene.without(feature)), name)
        // The same writing in both, so that only the landscape can differ.
        val with = LivingPicture.of(card(met.scene), view)
        val without = LivingPicture.of(card(met.scene.without(feature)), view)
        val counts = (0..34).map { n -> with.at(met.tick + n).data.let { a -> val b = without.at(met.tick + n).data; a.indices.count { a[it] != b[it] } } }
        val least = clear(feature)
        when (feature) {
            Feature.FISH, Feature.SHOOTING_STARS -> assertTrue(counts.take(15).max() >= least && counts.indexOfFirst { it > 0 } in 2..8, "$name: $counts")
            // It blinks, fireflies glow and fade, and butterflies close their wings.
            Feature.OWL, Feature.FIREFLIES, Feature.BUTTERFLIES -> assertTrue(counts.subList(3, 15).count { it >= least } >= 6, "$name: $counts")
            // One of several may pass behind the digits later on.
            else -> assertTrue(counts.subList(4, 15).all { it >= least } && counts.drop(15).all { it * 2 >= least }, "$name: $counts")
        }
    }

    @Test
    fun `nothing is promised that cannot be seen`() {
        assertNull(Encounters.with(Feature.HOLIDAY_NAMES, Look(condition = false), View.Whole))
        // A flat widget ends above the reeds.
        assertNull(Encounters.with(Feature.HERON, Look(), View.of(257, 147, true, 0)))
    }

    @Test
    fun `the same wish leads to the same moment, and quickly`() {
        val view = view("square", Look())
        Feature.entries.forEach { Encounters.with(it, Tour.look(Look()), Tour.view) }
        for (feature in Feature.entries) {
            val start = System.nanoTime()
            val met = assertNotNull(Encounters.with(feature, Tour.look(Look()), Tour.view))
            val millis = (System.nanoTime() - start) / 1_000_000
            val again = assertNotNull(Encounters.with(feature, Tour.look(Look()), Tour.view))
            assertEquals(met.scene.date to met.scene.hour, again.scene.date to again.scene.hour)
            assertEquals(met.tick, again.tick)
            // On an ordinary PC it takes less than a tenth of this.
            assertTrue(millis < 1500, "$feature takes $millis ms")
        }
    }

    @Test
    fun `the tour shows everything, several things at a time`() {
        assertEquals(Feature.entries.toSet(), Outing.entries.flatMap { it.features }.toSet())
        for (own in looks.values) for (outing in Outing.entries) {
            val start = System.nanoTime()
            val met = assertNotNull(Encounters.on(outing, { true }, Tour.look(own), Tour.view), "$outing")
            assertEquals(outing.features, met.met, "$outing")
            assertTrue((System.nanoTime() - start) / 1_000_000 < 4000 && met.tick in 0..Loop.TICKS_PER_HOUR - 36, "$outing")
        }
    }

    @Test
    fun `the tour respects what has been switched off`() {
        assertNull(Encounters.on(Outing.MISTY_MORNING, { it != Feature.DEER }, Tour.look(Look()), Tour.view))
        val met = assertNotNull(Encounters.on(Outing.SUMMER_EVENING, { it != Feature.HERON }, Tour.look(Look()), Tour.view))
        assertTrue(Feature.HERON !in met.met && !met.scene.preferences.shows(Feature.HERON))
    }
}
