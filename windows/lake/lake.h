/* The lake, its weather and its writing: what lake.dll (Kotlin) offers to the player (Rust).
 *
 * Everything belongs to one thread. Texts are UTF-8 with their length in bytes. Times are milliseconds since 1970.
 * Nothing here talks to Windows, the network or files. No function lets an exception out: what fails returns
 * LAKE_FAILED and leaves the last good state. */
#pragma once
#include <stdint.h>

#define LAKE_FAILED (-2)

/* Opens the lake for a picture of width x height scene pixels, 200 to 2048 each. What part of the world that is, the lake
 * decides. Returns 0 or LAKE_FAILED, as lake_settings and lake_forecast do. */
int32_t lake_open(int32_t width, int32_t height);
/* Gives the memory of the lake back at once. lake_open does the same if a lake is still open. */
void lake_close(void);

/* The settings that concern lake or writing, as lines "key = value", with nothing left to guess ("auto" is resolved
 * by the player):
 *   language = de | en | es | fr | it | nl | pl | pt
 *   degrees = celsius | fahrenheit        rain = litres | millimetres | inches     wind = km/h | m/s | mph
 *   clock = 24 | 12                       strip = 12 hours | 20 hours | day | off  animals = 0..100
 *   place = name of the place             zone = IANA name (only for telling, the offsets come with the forecast)
 * Unknown keys are ignored, so either side may be newer. Without a strip the picture shows less meadow; it then lies
 * somewhere else, so ask lake_levels again. */
int32_t lake_settings(const char *text, int32_t length);

/* The answer of the weather service, and when it was fetched. `offsets` are pairs: from this moment on (ms) the place
 * is so many seconds ahead of UTC; the first pair holds for everything before it as well. Without a forecast the lake
 * shows quiet fair weather by the clock and no writing. Length 0 forgets the forecast (another place); pairs then tell
 * the clock until the next one, without any it stays as it was, at first UTC. */
int32_t lake_forecast(const char *json, int32_t length, int64_t fetched, const int64_t *offsets, int32_t pairs);

/* Areas in scene pixels of the picture (left, top, right, bottom) where writing stands on the main screen and the sky
 * keeps calm. They may change at any time, also many times a second while somebody drags the writing about: the sky
 * follows softly within a minute. Sun and moon step back while they pass behind the writing. */
void lake_calm(const int32_t *areas, int32_t count);

/* Draws the picture for this moment, to be called every 200 ms. Returns first changed row | last changed row << 16,
 * or -1 if nothing changed. After a pause of more than some seconds the whole present picture is drawn at once. After less
 * than a minute weather that was just changing goes on from where it would be by now; after more nothing is left of the old
 * picture. `steady` is a clock that runs like `now` but that nobody sets: the picture moves by it, so that it neither jumps
 * nor stops when somebody sets the time of day. Only a leap of `now` by more than ten minutes counts as a pause. */
int32_t lake_draw(int64_t now, int64_t steady);

/* width x height bytes, one level (0 to 3) per pixel, row by row. Stays at the same place until lake_settings or
 * lake_close. */
const uint8_t *lake_levels(void);
/* Four colours 0x00RRGGBB, darkest first. */
void lake_colours(uint32_t *four);

/* The writing for this moment. Returns the number of bytes in `out`, 0 if nothing has changed since the last call, or
 * a negative number of bytes that is enough if `room` is too small (then call again). All numbers are little endian, 4 bytes:
 *   count of blocks; for each block
 *     what (0 temperature with place and weather, 1 hours), width, height,
 *     tile width, tile height, tile bytes (level or 255 for clear) padded to 4; it begins in the upper left corner,
 *     count of lines; for each line
 *       x, baseline, size (all three float), level (0 to 4), align (0 left, 1 centre, 2 right), length in bytes, text padded to 4
 * The block of the hours is as large at any hour and in any weather, and its bars have fixed places in it: the outer ones
 * begin and end 6 pixels inside, so that the words below them have room. When a forecast runs out it has fewer bars, and
 * with less than five coming hours there is no such block.
 * Where a block stands on the screen is the player's business. Cheap enough to be asked once a second; the content
 * changes with the minute at most. */
int32_t lake_blocks(int64_t now, uint8_t *out, int32_t room);

/* One line for the tip of the icon, like "Seeblick 7° · Cloudy", or only the place. Same return values as lake_blocks. */
int32_t lake_tip(int64_t now, char *out, int32_t room);

/* The address to ask the weather service, for latitude and longitude. Same return values as lake_blocks, but never 0. */
int32_t lake_address(double latitude, double longitude, char *out, int32_t room);

/* Tidies the memory; takes about 0.2 ms. To be called every 50 pictures, and when the lake goes to rest. */
void lake_collect(void);
