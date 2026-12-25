package app.seewetter.desktop

import java.time.ZoneId

/** Runs [body] in a world where the zone it asks for has these offsets, whatever its name. */
internal fun <T> inZone(offsets: Offsets, body: () -> T): T {
    ZoneId.rules = offsets::at
    return body()
}
