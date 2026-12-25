package app.seewetter.scene

/** What a picture of the widget costs, painted from scratch and as a living one. Started by hand. */
object WidgetBench {
    @JvmStatic
    fun main(args: Array<String>) {
        val scenes = linkedMapOf("noon" to SceneState(12.5f), "rain" to SceneState(15f, weather = Weather.HeavyRain), "night" to SceneState(23f), "fog" to SceneState(9f, weather = Weather.Fog))
        val card = { s: SceneState -> Card(s, "Ort", "Wetter", 12, List(24) { HourValue(it.toFloat(), false) }, s.hour.toInt()) }
        for (round in 0..1) for ((name, state) in scenes) {
            fun median(times: Int, what: (Int) -> Unit) = List(times) { i -> System.nanoTime().let { t -> what(i); System.nanoTime() - t } }.sorted()[times / 2] / 1e6
            val wide = median(400) { SceneRenderer.landscape(state.copy(tick = it), View(-118, -14, 512, 288, false)) }
            val living = median(20) { LivingPicture.of(card(state.copy(tick = it)), View.Whole) }
            if (round == 1) println("%-6s landscape 512x288 %.2f ms, living picture of the widget %.0f ms".format(name, wide, living))
        }
    }
}
