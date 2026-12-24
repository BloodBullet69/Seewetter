package app.seewetter.scene

/** The lake for the weather page: a [picture] of its own without the [number], which stays where it is when the lake moves up. */
class Lake(val picture: LivingPicture, val number: Int?, private val size: DigitSize, /** Sun and moon: pushed up with the lake they pass behind the writing. */ val discs: List<Areas.Field> = emptyList()) {
    /** The number as a layer of its own while it rolls [from] another one; [roll] runs from 0 to 1. */
    fun digits(from: Int? = number, roll: Float = 1f): Levels {
        val view = picture.view
        val layer = Levels(View(view.left, view.top, view.width, minOf(view.height, 90)).let { if (it.flat == view.flat) it else View(view.left, view.top, view.width, view.height, false) })
        layer.data.fill(Levels.CLEAR)
        if (number != null) PixelDigits.draw(layer, from ?: number, number, roll, size)
        return layer
    }
}

/** The lake as a whole screen. Below its [BANK] there is only dark meadow, on which everything else is written. */
object Lakeside {
    /** From this row on the meadow is free, apart from a few flowers. */
    const val BANK = 218

    /** So many rows above the bank the summit still stands clear below the writing. */
    const val LEAST = 212
    private const val FLOWERS = 20

    /** The lake [columns] wide, with [above] rows of land and sky over the bank. */
    fun view(columns: Int, above: Int) = View(Math.floorDiv(SCENE_WIDTH - columns, 2), BANK - above, columns, above + FLOWERS, false)

    /** Colours and animals are those of the [own] widget, the writing is the same for everyone; in a [low] window the number is small. */
    fun look(own: Look, low: Boolean = false) = own.copy(
        digits = if (low) DigitSize.SMALL else DigitSize.LARGE, range = true, place = true, condition = true, placeSize = TextSize.NORMAL, conditionSize = TextSize.LARGE, rangeSize = TextSize.LARGE,
        strip = Strip.NONE, signs = SignSpot.NONE,
    )

    /** [clock] is the part of the hour that has passed on the wall, for the picture may be of another one. */
    fun of(card: Card, view: View, still: Boolean, clock: Float = card.scene.hour % 1f): Lake {
        val nothing = Levels(View(view.left, view.top, 1, 1), byteArrayOf(Levels.CLEAR))
        val size = card.scene.preferences.look.digits
        val discs = card.scene.copy(quiet = card.quiet(view)).discs().filter { it.visible > 0.5f }.map { Areas.Field(it.x - it.radius, it.y - it.radius, it.x + it.radius, it.y + it.radius) }
        if (!still) return LivingPicture.of(card, view, clock).run { Lake(LivingPicture(view, palette, base, parts, falling, nothing, texts), card.temperature, size, discs) }
        return with(SceneRenderer) {
            val scene = card.scene.respected().copy(quiet = card.quiet(view))
            val picture = landscape(scene, view)
            val writing = Writing(card, view, picture.palette, Levels(view, picture.levels.data.copyOf()), scene.discs())
            writing.calm(picture.levels)
            Lake(LivingPicture(view, picture.palette, picture.levels, emptyList(), emptyList(), nothing, writing.texts), card.temperature, size, discs)
        }
    }
}
