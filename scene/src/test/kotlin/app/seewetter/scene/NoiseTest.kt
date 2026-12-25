package app.seewetter.scene

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class NoiseTest {
    /** Pictures are compared by the bit, so the quick way may not differ in the last one either. */
    @Test
    fun `a whole row at once gives the same values`() {
        val random = Random(1)
        repeat(200) { seed ->
            val y = random.nextFloat() * 80f - 40f
            val per = 3f + random.nextFloat() * 50f
            val from = random.nextInt(-4000, 4000)
            val row = Noise.Row(y, seed)
            val bands = Noise.Bands(y, seed)
            val far = Noise.Bands(y.toDouble(), seed)
            for (x in from..from + 300) {
                assertEquals(Noise.value(x / per, y, seed), row.value(x / per))
                assertEquals(Noise.fbm(x / per, y, seed), bands[x / per])
                val away = (x + 1e9) / per
                assertEquals(Noise.fbm(away, y.toDouble(), seed), far[away])
            }
        }
    }
}
