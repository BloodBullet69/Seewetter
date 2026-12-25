package app.seewetter

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.seewetter.scene.LivingPicture
import app.seewetter.scene.TextSize
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** One question of a panel: its name, what belongs to it, and at most a line that helps. */
@Composable
fun Question(name: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    content()
    if (hint != null) Hint(hint)
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

private val round = RoundedCornerShape(14.dp)

/** A choice of a few words side by side; below each other when large writing leaves no room. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, chosen: T, style: (T) -> TextStyle = { TextStyle.Default }, choose: (T) -> Unit) {
    val large = LocalDensity.current.fontScale > 1.35f && options.size > 2
    val haptic = LocalHapticFeedback.current
    @Composable
    fun Option(value: T, name: String, modifier: Modifier) {
        val on = value == chosen
        val ground by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, label = "choice")
        Box(
            modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(11.dp)).background(ground).selectable(on, role = Role.RadioButton) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); choose(value) }.padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Only names that say where they may be divided; the others would be divided too early.
            val hyphens = if ('\u00AD' in name) Hyphens.Auto else Hyphens.None
            Text(name, style = MaterialTheme.typography.bodyMedium.merge(style(value)).copy(hyphens = hyphens), fontWeight = if (on) FontWeight.SemiBold else style(value).fontWeight, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    val frame = Modifier.fillMaxWidth().clip(round).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp).selectableGroup()
    if (large) Column(frame) { for ((value, name) in options) Option(value, name, Modifier.fillMaxWidth()) }
    else Row(frame) { for ((value, name) in options) Option(value, name, Modifier.weight(1f)) }
}

/** Five letters, each as large as what it stands for. */
@Composable
fun <T> Sizes(options: List<T>, chosen: T, of: String, choose: (T) -> Unit) {
    val names = listOf(say(R.string.size_1), say(R.string.size_2), say(R.string.size_3), say(R.string.size_4), say(R.string.size_5)).let { if (options.size == 3) it.subList(1, 4) else it }
    val sizes = if (options.size == 3) listOf(14, 20, 27) else listOf(12, 15, 19, 24, 29)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    Row(Modifier.fillMaxWidth().clip(round).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp).selectableGroup()) {
        options.forEachIndexed { i, value ->
            val on = value == chosen
            val ground by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, label = "size")
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(11.dp)).background(ground).selectable(on, role = Role.RadioButton) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); choose(value) }
                    .semantics { contentDescription = "$of ${names[i]}" },
                contentAlignment = Alignment.Center,
            ) { Text("A", fontSize = with(density) { sizes[i].dp.toSp() }, lineHeight = with(density) { 32.dp.toSp() }, fontWeight = FontWeight.Medium, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

val textSizes = TextSize.entries.toList()

@Composable
fun Toggle(name: String, on: Boolean, hint: String? = null, glyph: Glyph? = null, change: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).toggleable(on, role = Role.Switch) { haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); change(it) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (glyph != null) Box(Modifier.widthIn(min = 24.dp), contentAlignment = Alignment.Center) { Pixels(glyph, tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge); if (hint != null) Hint(hint) }
        Switch(on, null)
    }
}

/** Many things that are there or not, as chips one can take in at a glance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(all: List<Pair<T, String>>, on: (T) -> Boolean, change: (T, Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((value, name) in all) {
            val chosen = on(value)
            Row(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(if (chosen) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                    .border(1.5.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                    .toggleable(chosen, role = Role.Checkbox) { haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff); change(value, it) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val ink = if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                // Its place stays when it goes, so that no other chip moves under the finger.
                Pixels(Glyph.CHECK, pixel = 1.5.dp, tint = if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent)
                Text(name, style = MaterialTheme.typography.bodyMedium, color = ink)
            }
        }
    }
}

/** A sample of the own widget: the part of the picture that a choice is about. Null while it is being drawn. */
class Sample(val picture: LivingPicture, val bitmap: Bitmap, val left: Float, val top: Float, val width: Float, val height: Float)

/** Choices one can see: every one a piece of the own widget as it would look then. */
@Composable
fun <T> Pictures(options: List<Pair<T, String>>, chosen: T?, samples: Map<T, Sample>, lettering: Lettering, columns: Int = 2, ratio: Float = 1.9f, choose: (T) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (line in options.chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for ((value, name) in line) {
                val on = value == chosen
                val edge by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "tile")
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); choose(value) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    val sample = samples[value]
                    Canvas(Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).border(if (on) 3.dp else 1.dp, edge, RoundedCornerShape(14.dp))) {
                        if (sample != null) (size.width / sample.width).let { scale -> widget(sample.picture, sample.bitmap, lettering, scale, (sample.picture.view.left - sample.left) * scale, (sample.picture.view.top - sample.top) * scale, 0f) }
                    }
                    Row(Modifier.padding(vertical = 6.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Four side by side have no room for more than their names.
                        if (on && columns < 4) Pixels(Glyph.CHECK, pixel = 1.5.dp, tint = MaterialTheme.colorScheme.primary)
                        Text(name, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.bodyMedium.fontSize, 0.5.sp), style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.SemiBold else null, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                    }
                }
            }
            repeat(columns - line.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** Something that wants to be done, not just read. */
@Composable
fun Notice(title: String, text: String?, action: String? = null, act: () -> Unit = {}) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    if (text != null) Hint(text)
    if (action != null) Main(action, act = act)
}

/** The one thing to do. */
@Composable
fun Main(name: String, modifier: Modifier = Modifier, glyph: Glyph? = null, act: () -> Unit) =
    Button(act, modifier.fillMaxWidth().heightIn(min = 54.dp)) { if (glyph != null) Pixels(glyph, Modifier.padding(end = 10.dp), 1.5.dp); Text(name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }

/** Everything else one could do: plainly a button, but a quiet one. */
@Composable
fun Aside(name: String, modifier: Modifier = Modifier, glyph: Glyph? = null, act: () -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(26.dp)).clickable(role = Role.Button, onClick = act).padding(horizontal = 18.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
) {
    if (glyph != null) Pixels(glyph, pixel = 1.5.dp, tint = MaterialTheme.colorScheme.primary)
    Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
}

/** A thin bar at the edge where lines end, as long as there is more than fits: without it nobody would look for the rest. */
@Composable
fun Modifier.scrollbar(scroll: ScrollState): Modifier {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
    return drawWithContent {
        drawContent()
        val more = scroll.maxValue
        if (more in 1 until Int.MAX_VALUE) {
            val (wide, air) = 3.dp.toPx() to 6.dp.toPx()
            val way = size.height - 2 * air
            val long = (way * size.height / (size.height + more)).coerceAtLeast(28.dp.toPx())
            drawRoundRect(ink, Offset(if (layoutDirection == LayoutDirection.Rtl) air else size.width - air - wide, air + (way - long) * scroll.value / more), Size(wide, long), CornerRadius(wide / 2))
        }
    }
}
