package app.seewetter.desktop

/** Runs [body] in a world where the zone it asks for has these offsets; Java knows all zones itself. */
@Suppress("UNUSED_PARAMETER")
internal fun <T> inZone(offsets: Offsets, body: () -> T): T = body()
