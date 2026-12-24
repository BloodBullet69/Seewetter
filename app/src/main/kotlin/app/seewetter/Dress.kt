package app.seewetter

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.seewetter.scene.Palette
import app.seewetter.scene.Palettes

/**
 * The pages of the app wear the colours of the lake: whatever the sky does right now, ground, light and writing are
 * taken from the same four colours as the picture, whose dark shore runs into the page without an edge.
 */
@Composable
fun Dress(palette: Palette?, content: @Composable () -> Unit) {
    val wanted = colors(palette ?: Palettes.Night)
    @Composable
    fun gliding(color: Color) = animateColorAsState(color, tween(600), label = "dress").value
    MaterialTheme(
        colorScheme = wanted.copy(
            primary = gliding(wanted.primary), onPrimary = gliding(wanted.onPrimary), background = gliding(wanted.background), surface = gliding(wanted.surface),
            onBackground = gliding(wanted.onBackground), onSurface = gliding(wanted.onSurface), onSurfaceVariant = gliding(wanted.onSurfaceVariant),
            surfaceContainer = gliding(wanted.surfaceContainer), surfaceContainerHigh = gliding(wanted.surfaceContainerHigh), outline = gliding(wanted.outline),
        ),
        typography = writing,
        content = content,
    )
}

/** The writing of the phone, a little closer together and firmer in its headings than usual. */
private val writing = Typography().run {
    fun TextStyle.close(weight: FontWeight? = null) = copy(letterSpacing = 0.sp, fontWeight = weight ?: fontWeight)
    copy(
        headlineMedium = headlineMedium.close(FontWeight.SemiBold), titleLarge = titleLarge.close(FontWeight.SemiBold), titleMedium = titleMedium.close(FontWeight.SemiBold), titleSmall = titleSmall.copy(fontSize = 16.sp).close(FontWeight.SemiBold),
        bodyLarge = bodyLarge.close(), bodyMedium = bodyMedium.close(), bodySmall = bodySmall.close(), labelLarge = labelLarge.close(), labelMedium = labelMedium.close(), labelSmall = labelSmall.close(),
    )
}

private fun colors(palette: Palette): ColorScheme {
    val ground = Color(palette.dark)
    val glow = Color(palette.glow)
    val panel = lerp(ground, Color(palette.mid), 0.2f).noBrighterThan(0.05f)
    val field = lerp(ground, Color(palette.mid), 0.38f).noBrighterThan(0.085f)
    val writing = lerp(glow, Color.White, 0.6f)
    return darkColorScheme(
        primary = glow, onPrimary = ground, primaryContainer = field, onPrimaryContainer = writing,
        secondary = Color(palette.light), onSecondary = ground, secondaryContainer = field, onSecondaryContainer = writing,
        background = ground, onBackground = writing, surface = ground, onSurface = writing,
        surfaceVariant = field, onSurfaceVariant = lerp(Color(palette.light), writing, 0.45f).readableOn(field),
        surfaceContainerLowest = ground, surfaceContainerLow = panel, surfaceContainer = panel, surfaceContainerHigh = field, surfaceContainerHighest = field,
        outline = lerp(Color(palette.light), field, 0.25f), outlineVariant = lerp(Color(palette.light), field, 0.65f),
    )
}

private fun contrast(a: Color, b: Color): Float = (maxOf(a.luminance(), b.luminance()) + 0.05f) / (minOf(a.luminance(), b.luminance()) + 0.05f)

/** Some scenes have a bright middle tone, on which nothing could be read any more. */
private fun Color.noBrighterThan(light: Float): Color = generateSequence(this) { lerp(it, Color.Black, 0.08f) }.first { it.luminance() <= light }

private fun Color.readableOn(ground: Color): Color = generateSequence(this) { lerp(it, Color.White, 0.12f) }.take(20).firstOrNull { contrast(it, ground) >= 5f } ?: Color.White
