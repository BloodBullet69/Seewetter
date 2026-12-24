package app.seewetter.scene

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class TongueTest {
    @AfterTest
    fun `leave it as it was`() { Tongue.rain = RainUnit.LITRES; Tongue.snow = SnowUnit.CENTIMETRES; Tongue.wind = WindUnit.KMH }

    private fun rain(litres: Float) = total(litres) + " " + Tongue.unit(false)
    private fun snow(centimetres: Float) = total(centimetres, true) + " " + Tongue.unit(true)

    @Test
    fun `rain and snow have units of their own`() {
        assertEquals("1,8 L", rain(1.8f)); assertEquals("5 cm", snow(5f)); assertEquals("Liter", Tongue.spoken(false))
        Tongue.rain = RainUnit.MILLIMETRES
        assertEquals("1,8 mm", rain(1.8f)); assertEquals("mm", Tongue.spoken(false))
        // One of them in inches leaves the other alone.
        Tongue.rain = RainUnit.INCHES
        assertEquals("0,07 Zoll", rain(1.8f)); assertEquals("5 cm", snow(5f)); assertEquals("1 Zoll", rain(25.4f))
        Tongue.rain = RainUnit.LITRES; Tongue.snow = SnowUnit.INCHES
        assertEquals("1,8 L", rain(1.8f)); assertEquals("2 Zoll", snow(5f))
    }

    @Test
    fun `wind and sight go together`() {
        assertEquals("36 km/h", Tongue.speed(36f)); assertEquals("23 km", Tongue.distance(23_000f))
        Tongue.wind = WindUnit.MS
        assertEquals("10 m/s", Tongue.speed(36f)); assertEquals("17 m/s", Tongue.speed(61f, gusts = true)); assertEquals("23 km", Tongue.distance(23_000f))
        Tongue.wind = WindUnit.MPH
        assertEquals("22 mph", Tongue.speed(36f)); assertEquals("14 mi", Tongue.distance(23_000f))
    }
}
