package app.seewetter

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.seewetter.scene.Align
import app.seewetter.scene.Area
import app.seewetter.scene.Areas
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.Loop
import app.seewetter.scene.Raster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * What the stage shows: the picture and where its parts are. [invented] tells that some of the weather is made up. A
 * moment that has to be seen from its beginning is played [from] a tick of its own instead of that of the clock, and
 * [told] says what it is and [spot] where to look; on the tour the picture itself says so, and [sights] is for those who
 * listen. A [soft] one dissolves the one before.
 */
class Shot(val picture: LivingPicture, val areas: Map<Area, Areas.Field>, val invented: Boolean = false, val from: Int? = null, val told: String? = null, val sights: String? = null, val spot: Areas.Field? = null, val soft: Boolean = false) {
    val staged: Boolean get() = told != null || sights != null
}

/** The picture in motion, as long as the page is in front. */
@Composable
fun frames(picture: LivingPicture?, from: Int? = null, soft: Boolean = false): State<Bitmap?> {
    val owner = LocalLifecycleOwner.current
    return produceState(null, picture) {
        if (picture == null) return@produceState
        val begun = System.currentTimeMillis()
        val old = value
        fun tick() = if (from == null) (System.currentTimeMillis() % 3_600_000 / Loop.TICK_MILLIS).toInt() else from + ((System.currentTimeMillis() - begun) / Loop.TICK_MILLIS).toInt()
        if (soft && old != null && old.width == picture.view.width && old.height == picture.view.height) withContext(Dispatchers.Default) {
            fun Bitmap.colours() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
            val (before, after) = old.colours() to picture.bitmap(tick()).colours()
            for (step in 1..DISSOLVE) { value = Bitmap.createBitmap(Raster.dissolve(before, after, old.width, step / (DISSOLVE + 1f)), old.width, old.height, Bitmap.Config.ARGB_8888); delay(45) }
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = withContext(Dispatchers.Default) { picture.bitmap(tick()) }
                if (picture.parts.isEmpty() && picture.falling.isEmpty()) break
                delay(Loop.TICK_MILLIS.toLong())
            }
        }
    }
}

/** Steps from one picture to the next. */
private const val DISSOLVE = 8

fun LivingPicture.bitmap(tick: Int = 0): Bitmap = at(tick).let { levels -> Bitmap.createBitmap(IntArray(levels.data.size) { palette[levels.data[it].toInt()] }, view.width, view.height, Bitmap.Config.ARGB_8888) }

/** Draws picture and writing, [left] and [top] in pixels of the canvas; [round] in scene pixels. */
fun DrawScope.widget(picture: LivingPicture, frame: Bitmap?, lettering: Lettering, scale: Float, left: Float, top: Float, round: Float = 20f) {
    val view = picture.view
    if (frame == null || frame.width != view.width || frame.height != view.height) return
    val edge = Path().apply { addRoundRect(RoundRect(left, top, left + view.width * scale, top + view.height * scale, CornerRadius(round * scale))) }
    drawIntoCanvas { canvas ->
        canvas.save()
        canvas.clipPath(edge)
        canvas.translate(left, top)
        // Shrunken pixels would flicker unless they are blended.
        drawImage(frame.asImageBitmap(), dstSize = IntSize(Math.round(view.width * scale), Math.round(view.height * scale)), filterQuality = if (scale < 1.6f) FilterQuality.Medium else FilterQuality.None)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = lettering.typeface }
        for (text in picture.texts) {
            paint.textSize = text.size * scale
            paint.textAlign = when (text.align) { Align.LEFT -> Paint.Align.LEFT; Align.CENTER -> Paint.Align.CENTER; Align.RIGHT -> Paint.Align.RIGHT }
            fun write(level: Int) {
                paint.color = picture.palette[level]
                canvas.nativeCanvas.drawText(text.drawn, (text.x - view.left) * scale, (text.baseline - view.top) * scale, paint)
            }
            write(text.level)
            for (cut in text.cuts) canvas.nativeCanvas.run {
                save()
                clipRect((cut.left - view.left) * scale, (cut.row - view.top) * scale, (cut.right - view.left) * scale, (cut.row + 1 - view.top) * scale)
                write(text.other)
                restore()
            }
        }
        canvas.restore()
    }
}

/** Where the widget lies on the stage: canvas pixels per scene pixel and its upper left corner. */
private class Camera(val scale: Float, val x: Float, val y: Float) {
    fun rect(field: Areas.Field, left: Int, top: Int) = Rect(x + (field.left - left) * scale, y + (field.top - top) * scale, x + (field.right - left) * scale, y + (field.bottom - top) * scale)

    companion object {
        fun whole(picture: LivingPicture, size: Size): Camera {
            val scale = minOf(size.width / picture.view.width, size.height / picture.view.height)
            return Camera(scale, (size.width - picture.view.width * scale) / 2, (size.height - picture.view.height * scale) / 2)
        }

        /** As near as [field] allows, but never nearer than the writing looks good, and without a gap beside the widget. */
        fun on(field: Areas.Field, picture: LivingPicture, size: Size, closest: Float = 1.3f): Camera {
            val view = picture.view
            val whole = minOf(size.width / view.width, size.height / view.height)
            val near = minOf(size.width / (field.right - field.left + 26f), size.height / (field.bottom - field.top + 22f)).coerceIn(whole, maxOf(whole, size.width / view.width * closest))
            fun place(room: Float, length: Float, middle: Float) = if (length * near <= room) (room - length * near) / 2 else (room / 2 - middle * near).coerceIn(room - length * near, 0f)
            return Camera(near, place(size.width, view.width.toFloat(), (field.left + field.right) / 2 - view.left), place(size.height, view.height.toFloat(), (field.top + field.bottom) / 2 - view.top))
        }
    }
}

/**
 * The widget as it is now, moving, with everything that can be changed in a frame of its own to tap on. Once a part is
 * [chosen], the picture comes closer to it and stays there.
 */
@Composable
fun Stage(shot: Shot?, lettering: Lettering, chosen: Area?, inviting: Boolean, modifier: Modifier = Modifier, choose: (Area) -> Unit) {
    // Everything here follows the picture, which counts from the left in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Scenery(shot, lettering, chosen, inviting, modifier, choose) }
}

@Composable
private fun Scenery(shot: Shot?, lettering: Lettering, chosen: Area?, inviting: Boolean, modifier: Modifier, choose: (Area) -> Unit) {
    val picture = shot?.picture
    val frame by frames(picture, shot?.from, shot?.soft == true)
    // The frames light up one after the other when the page opens, and are quiet from then on.
    val greeting = remember { Animatable(0f) }
    LaunchedEffect(picture == null, inviting) { if (picture != null && inviting) greeting.animateTo(1f, tween(1700, 350)) }
    val light = remember { Animatable(0f) }
    LaunchedEffect(chosen) {
        light.snapTo(if (chosen == null) 0f else 1f)
        if (chosen != null) light.animateTo(0f, tween(900, 700))
    }
    BoxWithConstraints(modifier.semantics { contentDescription = say(R.string.preview) }) {
        if (picture == null) { Waiting(); return@BoxWithConstraints }
        val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        // Wherever it rains, all the hours above it stay in sight.
        val target = chosen?.let { shot.areas[it] }?.let { if (chosen == Area.RAIN) Areas.Field(picture.view.left.toFloat(), it.top - 20f, picture.view.right + 1f, it.bottom) else it }
        // An owl is only a few pixels large: the picture goes and looks for it.
        val aim = shot.spot?.let { Camera.on(Areas.Field(it.left - 24f, it.top - 18f, it.right + 24f, it.bottom + 18f), picture, size, closest = 2.4f) } ?: target?.let { Camera.on(it, picture, size) } ?: Camera.whole(picture, size)
        @Composable
        fun gliding(value: Float) = animateFloatAsState(value, spring(stiffness = Spring.StiffnessMediumLow), label = "camera").value
        val camera = Camera(gliding(aim.scale), gliding(aim.x), gliding(aim.y))
        val view = picture.view
        val glow = Color(picture.palette.glow)
        val dark = Color(picture.palette.dark)
        val density = LocalDensity.current
        val widget = Rect(camera.x, camera.y, camera.x + view.width * camera.scale, camera.y + view.height * camera.scale)
        val zones = with(density) { shot.areas.mapValues { (area, field) -> camera.rect(field, view.left, view.top).framed(area, 5.dp.toPx(), if (inviting) 20.dp.toPx() else 0f, widget) } }
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))) {
            widget(picture, frame, lettering, camera.scale, camera.x, camera.y)
            val corner = CornerRadius(10.dp.toPx())
            fun border(rect: Rect, color: Color, wide: Dp, dashed: Boolean, alpha: Float) =
                drawRoundRect(color, rect.topLeft, rect.size, corner, Stroke(wide.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())) else null), alpha)
            if (inviting) zones.values.sortedBy { it.left + it.top * 3 }.forEachIndexed { i, rect ->
                // Each lights up for a moment, in the order in which one reads.
                val turn = (greeting.value * (zones.size + 1.5f) - i).coerceIn(0f, 2.5f) / 2.5f
                drawRoundRect(glow, rect.topLeft, rect.size, corner, alpha = 0.3f * kotlin.math.sin(turn * Math.PI.toFloat()))
                border(rect, dark, 4.dp, false, 0.4f)
                border(rect, glow, 1.5.dp, true, 0.95f)
            }
            if (chosen != null && shot.spot == null) zones[chosen]?.let { rect ->
                if (chosen != Area.SCENE && light.value > 0f) drawPath(Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, this@Canvas.size)); addRoundRect(RoundRect(rect, corner)) }, dark, 0.5f * light.value)
                border(rect, dark, 5.dp, false, 0.35f)
                border(rect, glow, 2.dp, false, 0.55f + 0.45f * light.value)
            }
        }
        // The landscape lies below everything else that can be tapped.
        val finger = with(density) { 48.dp.toPx() }
        for ((area, rect) in zones.entries.sortedByDescending { it.value.width * it.value.height }.sortedByDescending { it.key == Area.SCENE }) if (area != chosen) {
            // Closer to one part, the others may lie outside of the stage, where they must not catch what is meant for the page.
            val seen = rect.intersect(Rect(Offset.Zero, size))
            if (seen.width < rect.width * 0.4f || seen.height < rect.height * 0.4f) continue
            val target = seen.atLeast(finger).let { it.translate(-minOf(it.left, 0f) + minOf(size.width - it.right, 0f), -minOf(it.top, 0f) + minOf(size.height - it.bottom, 0f)) }
            Box(
                Modifier.offset { IntOffset(target.left.toInt(), target.top.toInt()) }.size(with(density) { target.width.toDp() }, with(density) { target.height.toDp() })
                    .clip(RoundedCornerShape(10.dp)).clickable(remember { MutableInteractionSource() }, androidx.compose.material3.ripple(color = glow), role = Role.Button, onClickLabel = say(R.string.change)) { choose(area) }
                    .semantics { contentDescription = area.title },
            )
        }
        if (inviting) {
            // Hours, temperatures and amounts, each with the drop before it.
            val words = picture.texts.filter { it.baseline > (shot.areas[Area.STRIP]?.top ?: Float.MAX_VALUE) }.map { text ->
                // "5 mm" is a good deal wider than "5 L".
                val em = if ('m' in text.text) 0.67f else 0.53f
                val wide = text.text.length * text.size * em
                camera.rect(Areas.Field(text.left(em) - if (text.align == Align.LEFT) 10f else 0f, text.baseline - text.size * 0.76f, text.left(em) + wide, text.baseline + 1f), view.left, view.top)
            }
            Labels(zones, words, size, glow, dark)
        }
    }
}

/**
 * A frame with a little [air], inside the widget. Landscape, strip and rain take its whole width, so that their edges
 * are in line; the landscape leaves room for the names that hang below the frames above it.
 */
private fun Rect.framed(area: Area, air: Float, names: Float, widget: Rect): Rect {
    val inner = widget.deflate(air)
    return when (area) {
        Area.SIGNS -> Rect(left - air, top - air, right + air, bottom + air * 0.6f)
        Area.SCENE -> Rect(inner.left, top + maxOf(air, names), inner.right, bottom - air * 1.5f)
        Area.STRIP -> Rect(inner.left, top - air, inner.right, bottom)
        Area.RAIN -> Rect(inner.left, top - air * 0.6f, inner.right, bottom + air)
        else -> inflate(air)
    }.intersect(inner)
}

private fun Rect.atLeast(edge: Float): Rect {
    val x = maxOf(0f, edge - width) / 2
    val y = maxOf(0f, edge - height) / 2
    return Rect(left - x, top - y, right + x, bottom + y)
}

/** The names of the parts, hanging below their frames where they hide nothing. They give way to each other and to the [words] in the picture. */
@Composable
private fun Labels(zones: Map<Area, Rect>, words: List<Rect>, stage: Size, glow: Color, dark: Color) {
    // The signs have the most room to move aside, so they come after their neighbours.
    val shown = zones.entries.sortedBy { listOf(Area.PLACE, Area.NUMBER, Area.SIGNS, Area.STRIP, Area.RAIN, Area.SCENE).indexOf(it.key) }
    val density = LocalDensity.current
    // Larger, they would hide what they name; everything else grows with the writing of the phone.
    CompositionLocalProvider(LocalDensity provides Density(density.density, minOf(density.fontScale, 1.25f))) { Layout({
        for ((area, _) in shown) Text(
            area.title, Modifier.clearAndSetSemantics { }.clip(RoundedCornerShape(50)).background(glow).padding(horizontal = 9.dp, vertical = 2.dp),
            color = dark, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }, Modifier.fillMaxSize()) { measurables, constraints ->
        val pills = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val gap = 4.dp.toPx()
        val taken = mutableListOf<Rect>()
        val places = shown.mapIndexed { i, (area, rect) ->
            val pill = pills[i]
            fun held(x: Float) = x.coerceIn(gap, maxOf(gap, stage.width - pill.width - gap))
            val x = held(when (area) { Area.PLACE -> rect.left; Area.NUMBER -> rect.right - pill.width; else -> rect.center.x - pill.width / 2f })
            // The landscape carries its name in the middle, strip and rain on their edges, away from signs on the meadow.
            val meadow = zones[Area.SIGNS]?.let { signs -> zones[Area.SCENE]?.let { signs.top > it.center.y } } == true
            val y = when (area) { Area.SCENE -> rect.center.y - pill.height / 2f; Area.STRIP -> (if (meadow) rect.bottom else rect.top) - pill.height / 2f; Area.RAIN -> rect.bottom - pill.height / 2f; Area.SIGNS -> if (meadow) rect.top - pill.height + gap / 4 else rect.bottom - gap / 4; else -> rect.bottom - gap / 4 }
            val wanted = Rect(x, y, x + pill.width, y + pill.height)
            // A little to the side is better than further down.
            val spots = (0..6).flatMap { down -> (0..18).flatMap { listOf(it, -it) }.map { aside -> wanted.translate(held(x + aside * gap) - x, down * pill.height / 3f) } }
            // Not over what is written elsewhere, if that can be helped.
            val written = zones.filterKeys { it != area && it in listOf(Area.PLACE, Area.NUMBER, Area.SIGNS) }.values.map { it.deflate(gap) } + words
            val beside = listOf(rect.center.y - pill.height / 2f, rect.top, rect.bottom - pill.height).map { Rect(rect.right + gap, it, rect.right + gap + pill.width, it + pill.height) }.filter { it.right < stage.width }
            val clear = (spots + beside).filter { spot -> taken.none { it.inflate(gap / 2).overlaps(spot) } }
            val free = clear.firstOrNull { spot -> written.none { it.overlaps(spot) } } ?: clear.firstOrNull() ?: wanted
            free.translate(0f, minOf(0f, stage.height - free.bottom)).also { taken += it }
        }
        layout(constraints.maxWidth, constraints.maxHeight) { pills.forEachIndexed { i, pill -> pill.place(places[i].left.toInt(), places[i].top.toInt()) } }
    } }
}

@Composable
private fun Waiting() = Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer))

val Area.title: String
    get() = when (this) { Area.PLACE -> say(R.string.place_and_texts); Area.NUMBER -> say(R.string.temperature); Area.SIGNS -> say(R.string.signs); Area.SCENE -> say(R.string.landscape); Area.STRIP -> say(R.string.strip); Area.RAIN -> say(R.string.rain) }

/** For the narrow bar at the bottom. */
val Area.brief: String
    get() = when (this) { Area.PLACE -> say(R.string.place); Area.NUMBER -> say(R.string.temperature); Area.SIGNS -> say(R.string.signs); Area.SCENE -> say(R.string.landscape); Area.STRIP -> say(R.string.hours); Area.RAIN -> say(R.string.rain) }

val Area.glyph: Glyph
    get() = when (this) { Area.PLACE -> Glyph.PLACE; Area.NUMBER -> Glyph.NUMBER; Area.SIGNS -> Glyph.SIGNS; Area.SCENE -> Glyph.SCENE; Area.STRIP -> Glyph.STRIP; Area.RAIN -> Glyph.RAIN }
