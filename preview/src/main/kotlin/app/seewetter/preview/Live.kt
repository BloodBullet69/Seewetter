package app.seewetter.preview

import app.seewetter.scene.Card
import app.seewetter.scene.Condition
import app.seewetter.weather.DayTimeline
import app.seewetter.weather.OpenMeteo
import java.io.File
import java.net.URI
import java.time.Instant
import javax.imageio.ImageIO

/** Today at a real place, hour by hour, from live data. */
internal fun live(out: File, scale: Int, latitude: Double, longitude: Double) {
    val forecast = OpenMeteo { URI(it).toURL().openStream().use { s -> s.readBytes().decodeToString() } }.forecast(latitude, longitude)
    val timeline = DayTimeline(forecast)
    val today = Instant.now().atZone(forecast.zone).toLocalDate()
    val bars = timeline.bars(today)
    (0..23).toList().parallelStream().forEach { h ->
        val scene = timeline.scene(timeline.momentOf(today, h).plusSeconds(600)).copy(tick = h * 211)
        ImageIO.write(Card(scene, "Live", Condition.text(scene), Math.round(scene.temperature), bars, h, notes = timeline.notes(timeline.momentOf(today, h).plusSeconds(600)), felt = Math.round(timeline.felt(timeline.momentOf(today, h)))).image(scale), "png", File(out, "%02d.png".format(h)))
    }
}
