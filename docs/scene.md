# The scene in detail, and its rules

Nothing blinks without a reason: `Household` and `Wildlife` decide from time of day, date, temperature, wind and weather; `Details` and `Landscape` only draw.

| Detail | When |
|---|---|
| Chimney | the colder, the stronger; always in frost and snow, off from about 16 °C; freshly lit in the morning |
| Smoke, clouds, rain, snow | follow wind direction and wind speed |
| Windows | lights follow the course of the day, later on weekends; open from 21 °C by day (18.5 °C once the light fades) if it is dry and not too windy |
| Washing line | dry, above 11 °C, during the day on some days |
| Lantern on the jetty | from dusk until morning |
| Ice | grows from the shore toward the middle; the boat then lies upside down on the jetty |
| Snowman | while snow lies; melts above 1 °C |
| Moon | real phase, and rises and sets accordingly; without a moon the Milky Way shows |
| Orion, Summer Triangle, Venus | by date and time |
| Shooting stars | clear nights, much more often around the Perseids and Geminids |
| Rainbow | sun and rain at the same time, sun low, opposite the sun |
| Fish | rare, more often at dusk and dawn, hardly ever in the cold |
| Visitors: birds, ducks, cat, heron, deer, owl, bats, migrating birds, butterflies, dragonfly, plane, satellite | by season, time of day and weather, see below |
| Fireflies | warm, still nights in June and July, about every second one |
| Hot-air balloon | rare, on calm, clear mornings and evenings |
| Birch, flowers, water lilies, forest | blossom, summer, autumn colors, bare, snow-covered |
| Christmas tree | December 1 to January 6, the fir is a little taller than usual, with string lights and a star; it is lit when it is dark and someone is awake, and day and night from December 24 to 26 |
| Pumpkin, fireworks | October 25 to November 1; New Year from midnight |

**Calm:** Every visitor has a timetable of its own with visits of different length, and most of them do not take place. At the default, about three out of four glances are calm, two visitors at once are rare and three the great exception. Those that do not go together do not meet. There are never any people.

**Switches** (`Preferences`): how often something is going on, and every detail on its own. The weather itself always shows.

The frequency of animals and other rare sights is a slider from 0 to 100 percent (`Frequency`):

| Slider | Calm glances |
|---|---|
| 0 % | nobody comes |
| 20 % | 87 of 100 |
| 40 % (default) | 73 of 100 |
| 60 % | 48 of 100 |
| 80 % | 14 of 100 |
| 100 % | almost none |

The settings Never, Rarely, Normal and Often of versions before 1.7 are read as 0, 20, 40 and 60.

**Line below the place** (`Condition`): always the weather, never what is happening at the lake. Sunrise and sunset come with their time. A holiday is added if the line stays within 26 characters and fits beside the number. If an alert already shows the time of the sunrise or sunset, it is not repeated here.

For all this the weather request also needs wind speed, wind direction, snow depth and the temperature of the past days (for the ice).

## Hour strip

- **Bars only:** 24 bars from 0 to 23 o'clock, past ones bright, coming ones dark. Sun, moon or drop move along with the time.
- **Some numbers:** the temperature on a bar every few hours, lowest and highest value brighter.
- **All numbers:** every hour with its temperature. When it gets tight, the degree sign goes first, then every second number.
- **Which hours?:** the next 12 or 20 hours, or the whole day. Bright bars are day, dark ones night; only in the bars-only strip is bright what is already over. If an old forecast no longer reaches far enough, today appears.
- **Now:** in the strip of coming hours, "now" is the first bar of the row, at the same scale as the others. It glows like a lantern: brightest color and two columns wider, but without a halo, which looked restless. It shows rain and snow like all the others. There is no weather icon there; the picture shows the weather. In the strip from 0 to 23 o'clock the icon still moves along with the time.
- **Gone stale:** if the widget is not redrawn for a long time, for example because the phone puts the app to sleep, "now" turns by itself into the hour of the picture, for example "12:00" (`WidgetDocument`, 1.4 hours after the hour began).
- **Air:** the row of coming hours is horizontally centered exactly. If nothing stands below the hour labels, 12 to 18 rows stay free there, about as much as at the sides; in flat widgets at least 5.
- **Sizes:** place, weather line, highest and lowest temperature, feels-like temperature, alerts and the temperatures at the bars each have five steps, XS to XL. With "All numbers" the room limits the size, so that no hour gets lost.
- **Size of the bars:** Small (5 to 28 scene pixels high, 6/10 of the hour spacing wide), Medium (13 to 36, 7/10), Large (16 to 46, 8/10). Dark ground always remains between two bars.
- **Heights** (`Rows`): feet of the bars at row 266, half suns 3 rows below, hour labels 17 rows below the feet, 11.5 without suns. Everything in the strip is placed relative to this, including the areas to tap (`Areas`).
- **Little room:** in small and square widgets the strip first moves up to 6 rows up the meadow, then large bars shrink, and the distance to the rain goes last. To keep the rain readable it may move up to 12 rows if there are no alerts on the meadow. It takes at most 29 rows from the sky, only very flat widgets more; the sun stays entirely in the picture.
- If alerts stand on the meadow, the strip moves down or the bars get lower, so that the alerts do not stand in the lake. Flowers bloom only above everything that is written.

## Alerts for rain, snow, wind and thunderstorms

- They cover the rest of the day, at least the next twelve hours, and appear only if something is coming: rain and snow from 0.15 liters or cm, gusts from 40 km/h, thunderstorms. Optionally a UV index of 6 or higher and the next sunrise or sunset.
- If it is already happening, the alert says "until" and the rest of the amount, otherwise "from". A single dry hour does not end the rain. Counting goes at most as far as the 20-hour strip reaches; if it lasts longer, the amount stands without a time. So "until 5" always means the next time it is 5.
- **Hours:** Open-Meteo gives rain, snow, thunderstorms, gusts and UV for the preceding hour, and temperature, clouds and fog for the instant. When reading, this is converted to the hour that begins. What was measured mostly as snow counts as snow, even if the weather code says rain.
- **Auto** looks for the spot: in full beside the place, in tall widgets below it, shortened beside the place, otherwise above the strip. Middle, Left and Bottom can be chosen as fixed spots. The spot depends only on shape and size, never on the time of day: sun and moon give way, and if need be they stay between mountain and writing all day. Long weather lines such as "Sunset 20:12" get a little smaller for this.
- **Rain and snow below the hours:** a band reaches from the first to the last wet hour; a single dry one does not end it. If it is already raining, it starts at "now" with the rest of the running hour. The amount always stands centered below its own band, never beside or below another. If it could not be centered at the edge, the bars move a little closer together; if amounts get in each other's way, they get smaller instead of dropping out.
- **Distance to the hours:** from the hour labels to the band 6.5 (Narrow), 11 (Normal) or 16 rows (Wide).
- **Amounts:** five sizes around 9 scene pixels (default L, about 11); the drop grows with them. Color: Bright, Muted like the hour labels, or White, the only fifth color in the picture (`Levels.WHITE`).
- **Four kinds** (`RainInfo`): Off, Line, Band, Graph. In addition Normal or Soft (`RainTone`): when soft, the rain hangs like a veil and steps back behind the hours.
- **Graph:** the rain hangs down from the band, the longer the heavier; from 1 liter per hour it has its full length, unless there is heavier rain to compare with. It measures 26 rows in tall widgets, 13 in square ones and at least 6; with twelve hours there is a number at every bar. On dry days the room belongs to the sky.
- Half suns for sunrise and sunset are available in every strip on request.

## Writing and sky

- The picture follows the writing (`Quiet`): the deep sky reaches down as far as the block of text at the left, clouds stay beside it, sun and moon rise to the right of it and are back on their usual path at noon. If there is no room at the top, they pass lower beside the mountain.
- A block of text always has one color (`Writing`). It turns dark only if most of what is behind it is really bright (tone 2 or 3). On a middle tone a bright patch would otherwise remain around the writing. There are no outlines or shadows.
- If a disc does end up behind it, for example in very small widgets, the letters invert exactly at its edge.

## Settings by tapping

- At the top is the real widget, moving and in its own shape (`Stage`). Every part has a frame with a name (`Areas`): place and texts, temperature, alerts, landscape, hour strip, rain. Tapping brings the part closer, and below it are only its switches (`Panels`).
- The picture holds still while you scroll. It moves only when another part is chosen.
- The bar at the very bottom always leads to all parts, including the ones that are switched off. Those are paler there.
- Three buttons concern the whole widget: Presets, Try out weather, More settings.
- Every change applies at once and can be taken back with "Undo". Every section also has "Reset this section" as soon as it differs from the state as shipped. That is why there are no confirmation questions, with one exception: applying the look to all widgets.
- A thin scrollbar at the right edge shows where there is more than fits (`Modifier.scrollbar`).
- You see what you choose before you choose it: strips, sizes, colors and weather are small cutouts of your own widget (`samples`), drawn quickly without motion (`Stills`).
- **Try out weather** shows the widget at any time of day and in any weather, and plays a whole day. The widget on the home screen does not change while you do.
- **Encounters** (`Encounters`): whoever switches on an animal or a detail sees it briefly at the top of the picture, at a moment when it really occurs. The rules of the lake are not bypassed for this.
- **Tour** (`Outing`, `Tour`): ten scenes through the year, 5 seconds each, in which several things come together. It starts by itself when "Animals and more" is opened for the first time; tapping moves on. Only the lake, the name of the scene and what there is to see are shown, without hours and alerts. What is switched off is missing.
- "Done" first closes the open section, then, on the main page, the app.
- If nothing is coming up, alerts, rain and presets show an example and say so.
- The app wears the four colors that the lake has at the moment (`Dress`). Surfaces that are too light are darkened so that everything stays readable.
- **Setup** (`Wizard`): place, always allow location, how much should be visible. Every answer applies at once; whoever leaves halfway comes back to the open question the next time. Without location as a permanent permission the second step is skipped.
- Large font: choices stand below each other instead of side by side. Landscape orientation: picture on the left, switches on the right.

## Languages

- All words are in `strings.xml`, one file per language: German, English, Spanish, French, Italian, Portuguese, Dutch, Polish and Arabic; English is the default. `scene` and `weather` only know `Word`, and the app fills in the translation (`Tongue`, `Say.kt`). Without the app, that is in tests and in the preview program, they speak German.
- Date, weekdays, decimal separator, first day of the week and clock come from the phone; digits are always 0 to 9.
- **Selectable** under "More settings": Language (Same as phone, or one of the languages; the list comes from the files, `LocaleConfig`), rain in liters, millimeters or inches, snow in centimeters or inches, wind in km/h, m/s or mph (then visibility in miles, too). Android remembers the language itself (`LocaleManager`); the units apply to all widgets.
- Without a choice of your own, the units follow the country of the phone and its measurement settings. In German they are always liters, centimeters and km/h.
- The clock style "22 Uhr" exists only in German. In other languages another notation takes its place; your own choice stays stored.

## The live lake

`LiveLake` is the lake for a screen that shows it all the time, such as a desktop. It is asked for the present picture every 200 ms and paints it in place; the widget does not use it.

- **Nothing is prepared in advance.** Water, reflections, smoke, lamps, stars, animals, rain and snow are painted at every tick for that moment. Sky, clouds, mountain and forest are painted a few rows per tick for the moment two seconds ahead at which they will be shown, and then taken as a whole.
- **After a break** (no call for more than five seconds) the whole picture is painted at once, so the first one that is seen is already the present one. If the break was shorter than a minute, weather that was just gliding is as far as it would have got by itself: whoever covers the lake for a moment does not find another day behind it.
- **At the house** (`Yard`) nothing stands there from one picture to the next. Washing is hung out piece by piece within some minutes, every day at another time; the snowman takes an hour, the pumpkin as well, and the fir grows for five hours before its lights go on. Icicles come and go pixel by pixel, one window is opened after the other, and in the small hours the boat takes some minutes to get onto the jetty. Only lamps are switched on and off at once. While nobody looks all of it is done at once.
- **Leaves and flowers** change a little every hour instead of all at midnight.
- **Two clocks:** the time of day decides about light and weather, and a steady clock that nobody sets moves everything. If the time of day is set by less than ten minutes, either way, light and weather follow little by little; only a greater leap counts as a break. A host with only one clock may pass just that, but then more than five seconds forward look like a break.
- **The sun's own day:** a day ends when the sun stands lowest, not at midnight, and sunrise and sunset are counted from the moment (`DayTimeline.live`, `SceneState.live`). So neither the change to summer time nor midnight moves sun, moon, stars or light, and in short northern nights dusk passes evenly into dawn. Other sources may tell the hours of the calendar day; `Tide` then evens out the differences.
- **Nothing jumps.** The widget works places out from hour, tick and wind; here they are added up (`Motion`, `Pace`, `Tide`), and weather, light and ice may only change so fast. Everything that would switch at a threshold fades instead. Single clouds move on by whole columns, not all at the same moment.
- **Nobody appears out of nothing** (`Visits`): animals come in from the side and leave again, and what has begun takes its course.
- **Writing** belongs to the host. It tells where any stands (`calm`), and within a minute clouds draw back from there, bands of cloud flatten and stars go out, pixel by pixel in the order of a raster (`Calm`). The sky gets no darker, for that would look like a shadow. Rain and snow thin out towards it, and no flowers grow behind it. Sun and moon keep their way, but while they pass behind the writing they turn pale as behind a thin veil, so that light letters stay readable in front of them.
- **Hours** on a desktop (`Blocks.hours`) keep one place at any hour and in any weather, only their labels change. There is no marker: in the strip of a whole day the bar of the present hour glows, as in the strip of coming hours. When a forecast runs out only the hours that are left are shown.
- **Known:** in the one night of the year in which the midnight sun ends, far beyond the Arctic Circle, the low sun vanishes and the light changes once in one step.
- **Lightning** strikes only at moments known one cycle ahead. The sky in its light is painted beforehand like every other distance, so a flash costs no more than any other tick.
- **The view** (`View.desktop`) puts the composition in the middle and shows more land at both sides (`Land.Desktop`) than a widget has, whatever its width. Below, the meadow has the rows that the hour strip and the taskbar need, and 41 fewer without the strip. Wide views also hold more stars, flowers, rain and clouds.
- **Little work:** noise that never changes is kept (`Terrain`), drifting noise is moved on by single values (`Stream`), and only pixels that were touched are put back (`NearMap`). Noise for a whole row takes the corners of its cells only once (`Noise.Row`).
- `Landscape` and `Details` are the same code for both. Without `Staging.motion` they paint the widget's pictures exactly as version 1.7 did, which `GoldenTest` watches. `LiveBench` measures and `LiveWatch` looks for sudden changes over whole days, in any weather; both are started by hand.
