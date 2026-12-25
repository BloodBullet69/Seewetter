@file:SuppressLint("RestrictedApi", "RestrictedApiAndroidX")

package app.seewetter

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.remote.core.operations.Header
import androidx.compose.remote.core.operations.TimeAttribute
import androidx.compose.remote.creation.RFloat
import androidx.compose.remote.creation.Rc
import androidx.compose.remote.creation.RemoteComposeContext
import androidx.compose.remote.creation.RemoteComposeWriter
import androidx.compose.remote.creation.RemoteComposeWriterAndroid
import androidx.compose.remote.creation.floor
import androidx.compose.remote.core.semantics.AccessibleComponent
import androidx.compose.remote.core.semantics.CoreSemantics
import androidx.compose.remote.creation.actions.HostAction
import androidx.compose.remote.creation.modifiers.RecordingModifier
import androidx.compose.remote.creation.modifiers.SemanticsModifier
import androidx.compose.remote.creation.profile.RcPlatformProfiles
import androidx.compose.remote.creation.sin
import app.seewetter.scene.say as told
import app.seewetter.scene.Word
import app.seewetter.scene.Align
import app.seewetter.scene.Levels
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Loop
import app.seewetter.scene.Part
import app.seewetter.scene.PngAtlas
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Turns a [LivingPicture] into a document that the launcher plays by itself. It only computes while it is drawn, so
 * a hidden widget costs nothing.
 */
object WidgetDocument {
    const val TAP = 1

    /** Pixels by which the area to tap on is larger than the widget on every side. */
    private const val BEYOND = 100f

    /** The label of the first bar, and for how many hours after the beginning of its hour it is true: with time to spare for the next drawing. */
    private val NOW get() = Word.NOW.told()
    private const val OLD = 1.4f

    /** Seconds by which a drawing may come early and still belong to its tick. */
    private const val SLACK = 0.01f

    /** The launcher waits so long between two drawings that there is one for every tick. */
    private const val FRAMES_PER_SECOND = 1000 / Loop.TICK_MILLIS

    /**
     * [hour] is what to write instead of "jetzt" once that is no longer true, and [since] when this hour began: should the
     * phone put the app to sleep for good, its last picture must not pass for the present.
     */
    fun write(living: LivingPicture, widthPx: Int, heightPx: Int, scale: Float, description: String, lettering: Lettering, hour: String, since: Instant): ByteArray {
        // The first level of Android 16 knows neither the frame limit nor the tag that carries it.
        val recent = Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1
        val tags = buildList {
            add(RemoteComposeWriter.HTag(Header.DOC_WIDTH, widthPx))
            add(RemoteComposeWriter.HTag(Header.DOC_HEIGHT, heightPx))
            add(RemoteComposeWriter.HTag(Header.DOC_CONTENT_DESCRIPTION, description))
            if (recent) add(RemoteComposeWriter.HTag(Header.DOC_DESIRED_FPS, FRAMES_PER_SECOND))
        }
        val writer = RemoteComposeWriterAndroid(if (recent) RcPlatformProfiles.WIDGETS_V7 else RcPlatformProfiles.WIDGETS_V6, *tags.toTypedArray())
        // The older header has no room for the description.
        if (!recent) writer.buffer.addRootContentDescription(writer.addText(description))
        // Android 17 reads out the picture and lets it be tapped if it says what it is. Before that the launcher crashes as
        // soon as a screen reader comes to such an element. There an area to tap on does both, being a plain view; devices
        // for developers draw a frame around it, which stays out of sight as long as it reaches beyond the widget.
        val told = Build.VERSION.SDK_INT >= 37
        if (!told) writer.addClickArea(TAP, description, -BEYOND, -BEYOND, widthPx + BEYOND, heightPx + BEYOND, "")
        val whole = RecordingModifier().fillMaxSize().let {
            if (told) it.then(SemanticsModifier(CoreSemantics(writer.addText(description), AccessibleComponent.Role.UNKNOWN.ordinal.toByte(), 0, 0, AccessibleComponent.Mode.SET.ordinal, true, true))).onClick(HostAction(TAP)) else it
        }
        RemoteComposeContext(writer).run {
            root {
                canvas(whole) {
                    Player(writer, this, living, widthPx.toFloat(), heightPx.toFloat(), scale, lettering, recent, hour, since).draw()
                }
            }
        }
        return writer.buffer().copyOf(writer.bufferSize())
    }

    private class Player(private val writer: RemoteComposeWriterAndroid, private val canvas: RemoteComposeContext, private val living: LivingPicture, private val width: Float, private val height: Float, private val scale: Float, private val lettering: Lettering, private val recent: Boolean, private val hour: String, private val since: Instant) {
        private val view = living.view

        /** Written only when something moves: a clock in the document alone would keep the launcher drawing. */
        private val tick: RFloat by lazy { floor((if (recent) slowClock() else canvas.ContinuousSec()) * (1000f / Loop.TICK_MILLIS)).flush() }

        /**
         * Seconds that ask for one drawing per tick and no more. The usual clock always asks for the next one, and
         * whenever something else touches the player, it starts one more series of drawings that never ends while it is
         * seen. Here every drawing asks for the next, but the last tick of a second waits for the next full one: so none
         * is skipped, and stray series fall into step within a second.
         *
         * There is an operation for just that, wakeIn. But the launcher learns the operations that came with 16.1 only
         * when it meets the first document, and if it reads two at once, right after a restart, it may miss some of them
         * for good and show an error instead of the widget. So everything here has to do with those of 16.0.
         */
        private fun slowClock(): RFloat {
            // Whoever listens to the full seconds is woken by them; the value itself is of no use.
            (canvas.Seconds() * 1f).flush()
            // The attribute counts how long it is until then, so what is past is negative. Told in hours it is exact to
            // half a millisecond; told in seconds or minutes, it would ask for constant drawing again. An hour in hand,
            // should the clock of the phone be set back.
            val start = canvas.addTimeLong(LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).minusHours(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            val seconds = (RFloat(writer, canvas.timeAttribute(start, TimeAttribute.TIME_FROM_NOW_HR)) * -3600f + SLACK).flush()
            canvas.conditionalOperations(Rc.Condition.LT, (seconds % 1f).flush().toFloat(), 1f - Loop.TICK_MILLIS / 1000f)
            // Told in seconds the attribute asks for the next drawing, and nothing else is wanted of it.
            canvas.timeAttribute(start, TimeAttribute.TIME_FROM_NOW_SEC)
            canvas.endConditionalOperations()
            return seconds
        }

        private fun x(scene: Int) = (scene - view.left) * scale
        private fun y(scene: Int) = (scene - view.top) * scale

        fun draw() {
            writer.painter.setAntiAlias(false).setFilterBitmap(false).setColor(living.palette.dark).commit()
            canvas.drawRect(0f, 0f, width, height)
            still(living.base)
            living.parts.forEach(::part)
            for (f in living.falling) falling(f)
            still(living.front)
            texts()
        }

        private fun image(frames: List<Levels>): Pair<Int, PngAtlas> = PngAtlas.of(frames, living.palette).let { writer.addBitmap(it.width, it.height, it.png) to it }

        private fun still(levels: Levels) {
            val (id, atlas) = image(listOf(levels))
            stamp(id, atlas, 0f, 0f, x(levels.view.left), y(levels.view.top))
        }

        /** One frame of the atlas, enlarged to whole blocks of screen pixels. */
        private fun stamp(id: Int, atlas: PngAtlas, fromX: Float, fromY: Float, toX: Float, toY: Float) {
            fun plus(a: Float, b: Float) = if (a.isNaN()) (RFloat(writer, a) + b).toFloat() else a + b
            canvas.drawScaledBitmap(
                id, fromX, fromY, plus(fromX, atlas.frameWidth.toFloat()), plus(fromY, atlas.frameHeight.toFloat()),
                toX, toY, plus(toX, atlas.frameWidth * scale), plus(toY, atlas.frameHeight * scale), Rc.ImageScale.FILL_BOUNDS, 1f, null,
            )
        }

        private fun part(part: Part) {
            val (id, atlas) = image(part.frames)
            val passed = ((tick + (part.every - part.start).toFloat()) % part.every.toFloat()).flush()
            val always = part.length >= part.every
            if (!always) canvas.conditionalOperations(Rc.Condition.LT, passed.toFloat(), part.length.toFloat())
            val count = part.frames.size
            val frame = if (count == 1) null else (floor(passed / part.step.toFloat()) % count.toFloat()).flush()
            val fromX = if (frame == null) 0f else ((frame % atlas.columns.toFloat()) * atlas.frameWidth.toFloat()).toFloat()
            val fromY = if (frame == null || count <= atlas.columns) 0f else (floor(frame / atlas.columns.toFloat()) * atlas.frameHeight.toFloat()).toFloat()
            fun moved(at: Float, speed: Float) = if (speed == 0f) at else (floor(passed * speed) * scale + at).toFloat()
            stamp(id, atlas, fromX, fromY, moved(x(part.view.left), part.speedX), moved(y(part.view.top), part.speedY))
            if (!always) canvas.endConditionalOperations()
        }

        /** The pattern has no seams: four copies side by side cover its area wherever it has slid to. */
        private fun falling(falling: app.seewetter.scene.Falling) {
            val (id, atlas) = image(listOf(falling.tile))
            val v = falling.tile.view
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            val slide = if (falling.sway == 0f) tick * falling.speedX else tick * falling.speedX + sin(tick * LivingPicture.SWAY) * falling.sway
            val dx = (((floor(slide) % w) + w) % w).flush()
            val dy = (floor(tick * falling.speedY) % h).flush()
            canvas.save()
            canvas.clipRect(x(v.left), y(v.top), x(v.right + 1), y(v.bottom + 1))
            for (row in 0..1) for (column in 0..1) {
                stamp(id, atlas, 0f, 0f, ((dx - column * w) * scale + x(v.left)).toFloat(), ((dy - row * h) * scale + y(v.top)).toFloat())
            }
            canvas.restore()
        }

        private val family = when (lettering) {
            Lettering.PLAIN, Lettering.BOLD -> androidx.compose.remote.creation.Painter.FONT_TYPE_DEFAULT
            Lettering.SERIF -> androidx.compose.remote.creation.Painter.FONT_TYPE_SERIF
            Lettering.TYPEWRITER -> androidx.compose.remote.creation.Painter.FONT_TYPE_MONOSPACE
        }

        private val ink = android.graphics.Rect()
        private val paper = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = lettering.typeface }

        private fun texts() {
            for (text in living.texts) {
                val x = (text.x - view.left) * scale
                // Text is hung up by the middle of its ink. Android 16.0 knows no other way, so the baseline is worked out here.
                paper.textSize = text.size * scale
                fun middle(written: String): Float {
                    paper.getTextBounds(written, 0, written.length, ink)
                    return (text.baseline - view.top) * scale + (ink.top + ink.bottom) / 2f
                }
                val middle = middle(text.text)
                val pan = when (text.align) { Align.LEFT -> -1f; Align.CENTER -> 0f; Align.RIGHT -> 1f }
                if (text.text == NOW) {
                    // Where nothing moves, somebody has to look at the clock now and then.
                    if (living.parts.isEmpty() && living.falling.isEmpty()) (canvas.Minutes() * 1f).flush()
                    val passed = (RFloat(writer, canvas.timeAttribute(canvas.addTimeLong(since.toEpochMilli()), TimeAttribute.TIME_FROM_NOW_HR)) * -1f).flush()
                    for ((condition, told) in listOf(Rc.Condition.LT to NOW, Rc.Condition.GTE to hour)) {
                        canvas.conditionalOperations(condition, passed.toFloat(), OLD)
                        writer.painter.setAntiAlias(true).setColor(living.palette[text.level]).setTextSize(text.size * scale).setTypeface(family, if (lettering == Lettering.BOLD) 700 else 400, false).commit()
                        canvas.drawTextAnchored(told, x, middle(told), pan, 0f, 0)
                        canvas.endConditionalOperations()
                    }
                    continue
                }
                fun write(level: Int) {
                    writer.painter.setAntiAlias(true).setColor(living.palette[level]).setTextSize(text.size * scale).setTypeface(family, if (lettering == Lettering.BOLD) 700 else 400, false).commit()
                    canvas.drawTextAnchored(text.drawn, x, middle, pan, 0f, 0)
                }
                write(text.level)
                for (cut in text.cuts) {
                    canvas.save()
                    canvas.clipRect((cut.left - view.left) * scale, (cut.row - view.top) * scale, (cut.right - view.left) * scale, (cut.row + 1 - view.top) * scale)
                    write(text.other)
                    canvas.restore()
                }
            }
        }
    }
}
