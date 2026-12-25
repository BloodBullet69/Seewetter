package app.seewetter

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.RemoteViews
import app.seewetter.scene.total
import app.seewetter.scene.Tongue
import app.seewetter.scene.Card
import app.seewetter.scene.Condition
import app.seewetter.scene.HourValue
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Note
import app.seewetter.scene.SceneState
import app.seewetter.scene.Sign
import app.seewetter.scene.SignSpot
import app.seewetter.scene.View
import app.seewetter.scene.Weather
import app.seewetter.weather.DayTimeline
import app.seewetter.weather.Forecast
import java.time.Instant
import java.time.LocalDateTime

/** Draws widgets from what is stored on the phone; the network is none of its business. */
object Painter {
    fun draw(context: Context, ids: List<Int>) {
        val manager = AppWidgetManager.getInstance(context)
        val store = Store(context)
        for (id in ids) try {
            val started = System.nanoTime()
            val settings = store.settings(id)
            val card = card(settings, settings.place?.let(store::forecast), Instant.now())
            val frame = frame(context, id, card)
            val living = LivingPicture.of(card, frame.view, LocalDateTime.now().minute / 60f).let { if (settings.moving) it else it.frozen() }
            val document = WidgetDocument.write(living, frame.width, frame.height, frame.scale, listOfNotNull(card.place, card.temperature?.let { say(R.string.degrees, it) }, card.felt?.let { say(R.string.feels_degrees, it) }, card.condition, *card.spoken().toTypedArray()).joinToString(), settings.lettering, card.scene.preferences.look.clock.label(card.selected), Instant.now().minusSeconds((card.scene.hour % 1f * 3600).toLong()))
            val views = RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(document)).build())
            // A widget without a place has to stay reachable.
            if (settings.opensOnTap || settings.place == null) views.setOnClickPendingIntent(WidgetDocument.TAP, open(context, id))
            manager.updateAppWidget(id, framed(context, views))
            store.drawn(id)
            Log.i(LakeWidget.TAG, "widget ${frame.width}x${frame.height} at ${frame.shrink}, scene ${living.view.width}x${living.view.height}, ${document.size / 1024} KB, ${living.parts.size} parts, ${(System.nanoTime() - started) / 1_000_000} ms")
        } catch (e: Throwable) {
            // Errors as well: whatever is missing on a phone, its owner should hear of it.
            Log.e(LakeWidget.TAG, "widget could not be drawn", e)
            store.failed(id, reason(e, store.settings(id).place?.name))
            // An older picture is better than none.
            if (!store.everDrawn(id)) runCatching { manager.updateAppWidget(id, RemoteViews(context.packageName, R.layout.widget_failed).apply { setTextViewText(R.id.failed, say(R.string.not_drawn_tap)); setOnClickPendingIntent(R.id.failed, open(context, id)) }) }
        }
    }

    /** The innermost cause and where it happened, without anything that could tell where somebody lives. */
    private fun reason(e: Throwable, place: String?): String {
        val cause = generateSequence(e) { it.cause }.take(8).last()
        val told = "${cause.javaClass.name}: ${cause.message}".replace(Regex("-?\\d+[.,]\\d+"), "…").let { if (place.isNullOrBlank()) it else it.replace(place, "…") }
        return (listOf(told.take(300)) + cause.stackTrace.take(5).map { "${it.className}.${it.methodName}:${it.lineNumber}" }).joinToString("\n")
    }

    /**
     * The launcher of Samsung phones with Android 16 is said to ignore a picture that does not come in an ordinary
     * layout, and "loading" would stay for good. From Android 17 on the picture stays bare, for the platform may refuse a
     * nested one there; should an older one refuse it, too, the bare picture has to do.
     */
    private fun framed(context: Context, picture: RemoteViews): RemoteViews = if (Build.VERSION.SDK_INT >= 37) picture else runCatching {
        RemoteViews(context.packageName, R.layout.widget_frame).apply {
            // The launcher may keep the frame from one update to the next.
            removeAllViews(R.id.frame)
            addView(R.id.frame, picture)
        }
    }.getOrDefault(picture)

    /** Size of a widget in pixels, how much smaller One UI shows it, and the part of the scene that suits it and its card. */
    class Frame(val width: Int, val height: Int, val shrink: Float, val scale: Float, val view: View)

    fun frame(context: Context, id: Int, card: Card): Frame {
        val density = context.resources.displayMetrics.density
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(id)
        // Upright, the launcher gives the smallest width and the largest height.
        val width = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) * density).toInt().takeIf { it > 0 } ?: 1000
        val height = (options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) * density).toInt().takeIf { it > 0 } ?: 1040
        // One UI may show widgets smaller than it lets them draw. What counts are the pixels on the screen.
        val shrink = options.getFloat("hsResizeRatio", 1f).takeIf { it in 0.3f..1f } ?: 1f
        val seenWidth = Math.round(width * shrink)
        val seenHeight = Math.round(height * shrink)
        // One scene pixel measures at least one density-independent pixel, else the text would be too small.
        val dot = maxOf(2, Math.round(density * shrink))
        return Frame(width, height, shrink, View.scale(seenWidth, seenHeight, dot) / shrink, View.fitting(seenWidth, seenHeight, dot, card.scene.preferences.look.bars, card::ground))
    }

    /** A made-up moment for the settings page: another hour of today, other weather, or a [scene] of its own. */
    class Trial(val hour: Float? = null, val weather: Weather? = null, val flash: Boolean = false, val scene: SceneState? = null)

    /** What to show now. Without usable weather the lake stays calm and the line under the place says what is missing. */
    fun card(settings: WidgetSettings, forecast: Forecast?, now: Instant, example: Boolean = false, trial: Trial? = null): Card {
        val place = settings.title.ifBlank { null } ?: settings.place?.name ?: if (settings.follow) say(R.string.my_location) else "Seewetter"
        if (forecast == null || !forecast.covers(now)) {
            val clock = LocalDateTime.ofInstant(now, forecast?.zone ?: java.time.ZoneId.systemDefault())
            val calm = SceneState(clock.hour + clock.minute / 60f, date = clock.toLocalDate(), sunrise = 7f, sunset = 19f, preferences = settings.preferences)
            val state = trial?.scene ?: trial?.weather?.let { calm.with(it).copy(flash = trial.flash) } ?: calm
            return Card(state, place, if (trial?.weather != null) Condition.text(state) else if (settings.place == null) say(R.string.choose_place) else say(R.string.no_weather_yet), temperature = null, hours = List(24) { HourValue(0f, false) }, selected = clock.hour)
        }
        val timeline = DayTimeline(forecast)
        val real = timeline.scene(now, settings.preferences)
        val scene = real.let { scene -> trial?.scene ?: trial?.weather?.let { scene.with(it).copy(flash = trial.flash) } ?: scene }
        fun shown(celsius: Float) = Math.round(if (settings.fahrenheit) celsius * 1.8f + 32f else celsius)
        // The hours below belong to today, whatever season the picture is in.
        val today = timeline.bars(real.date)
        val hour = scene.hour.toInt()
        // An old forecast may end too early to look ahead: then today has to do.
        val ahead = settings.preferences.look.ahead.takeIf { it > 0 }?.let { timeline.ahead(real.date, timeline.begun(now), it) }
        val hours = ahead ?: today
        val notes = timeline.notes(now)
        // On a dry and calm day the settings page still has to show what its switches are about.
        val invent = example && notes.none { it.sign in settings.preferences.look.signKinds }
        return Card(
            scene, place, Condition.text(scene), shown(scene.temperature), if (example && hours.none { it.litres >= 0.1f || it.fresh >= 0.05f }) hours.mapIndexed { i, h -> EXAMPLE_RAIN.getOrNull(i - if (ahead != null) 2 else 14)?.let { HourValue(h.temperature, true, litres = it) } ?: h } else hours, hour,
            range = shown(today.minOf { it.temperature })..shown(today.maxOf { it.temperature }),
            first = if (ahead != null) (timeline.begun(now) + 1) % 24 else null, degrees = ::shown, current = timeline.current(now),
            felt = if (settings.felt) shown(timeline.felt(now)) else null,
            notes = if (invent) exampleNotes(hour, settings.preferences.look.signKinds) else notes, measure = measure(settings.lettering),
        )
    }

    /** Snow needs frost to lie, and rain would look odd on a frozen lake. */
    private fun SceneState.with(weather: Weather): SceneState {
        val degrees = if (weather.snow > 0f) minOf(temperature, -1f) else if (weather.rain > 0f) maxOf(temperature, 3f) else temperature
        return copy(weather = weather, temperature = degrees, snowCover = if (weather.snow > 0f) 1f else if (weather.rain > 0f) 0f else snowCover, ice = if (weather.rain > 0f) 0f else ice)
    }

    /** The instant at which today's clock shows [hour]. */
    fun today(forecast: Forecast?, hour: Float): Instant {
        val zone = forecast?.zone ?: java.time.ZoneId.systemDefault()
        return java.time.LocalDate.now(zone).atTime(java.time.LocalTime.ofSecondOfDay((hour.coerceIn(0f, 23.98f) * 3600).toLong())).atZone(zone).toInstant()
    }

    private val EXAMPLE_RAIN = listOf(0.4f, 1.2f, 0.8f, 0.6f)

    private fun exampleNotes(hour: Int, wanted: Set<Sign>) =
        listOf(Note(Sign.RAIN, total(3f) + " " + Tongue.unit(false), from = (hour + 3) % 24), Note(Sign.WIND, Tongue.speed(50f, gusts = true)), Note(Sign.THUNDER, null, from = (hour + 4) % 24), Note(Sign.SNOW, total(4f, true) + " " + Tongue.unit(true)), Note(Sign.UV, "UV 7")).filter { it.sign in wanted }.take(3)

    fun measure(lettering: Lettering): (String, Float) -> Float {
        val paper = android.graphics.Paint().apply { typeface = lettering.typeface; textSize = 100f }
        return { text, size -> paper.measureText(text) * size / 100f }
    }

    /** The signs in words, for those who listen to the widget. */
    private fun Card.spoken(): List<String> = notes.filter { scene.preferences.look.run { signs != SignSpot.NONE && it.sign in signKinds } }.map { note ->
        val name = when (note.sign) { Sign.THUNDER -> say(R.string.thunderstorm); Sign.SNOW -> say(R.string.snow); Sign.RAIN -> say(R.string.rain); Sign.WIND -> say(R.string.gusts); Sign.UV -> say(R.string.sunburn); Sign.SUNRISE -> say(R.string.sunrise); Sign.SUNSET -> say(R.string.sunset) }
        "$name ${note.text(scene.preferences.look.clock)}"
    }

    private fun open(context: Context, id: Int): PendingIntent = PendingIntent.getActivity(
        context, id,
        Intent(context, SetupActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).setData(Uri.parse("seewetter:widget/$id")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun planNext(context: Context) {
        if (LakeWidget.ids(context).isEmpty()) return
        val alarms = context.getSystemService(AlarmManager::class.java)
        val at = LakeWidget.nextQuarter(Instant.now()).toEpochMilli()
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, LakeWidget.alarm(context)) else alarms.setWindow(AlarmManager.RTC, at, 10 * 60_000L, LakeWidget.alarm(context))
    }
}
