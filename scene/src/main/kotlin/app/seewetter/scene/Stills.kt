package app.seewetter.scene

/** One moment of a widget without anything that moves: many times faster than a [LivingPicture], for small samples. */
object Stills {
    fun of(card: Card, view: View): LivingPicture = with(SceneRenderer) {
        val scene = card.scene.respected().copy(quiet = card.quiet(view))
        val picture = landscape(scene, view)
        val writing = Writing(card, view, picture.palette, Levels(view, picture.levels.data.copyOf()), scene.discs())
        writing.calm(picture.levels)
        HourBars.draw(picture.levels, card)
        if (card.temperature != null) PixelDigits.draw(picture.levels, card.temperature, card.temperature, 1f, card.scene.preferences.look.digits)
        writing.draw(picture.levels)
        LivingPicture(view, picture.palette, picture.levels, emptyList(), emptyList(), Levels(View(view.left, view.top, 1, 1), byteArrayOf(Levels.CLEAR)), writing.texts)
    }
}
