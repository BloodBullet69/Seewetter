# Weather page

The weather part of the app has an internal version number of its own (`WEATHER_VERSION`), independent of the version of the app.

## Structure

- **Picture** (`Lakeside`): the same painter as in the widget, as wide as the screen. Colors, animals and font come from the widget. The number lies on a layer of its own, so that it stays put while the lake moves up.
- **Scrolling:** the lake follows until the summit arrives below the writing. After that the rest disappears under the bank and dissolves there in a dither pattern.
- **Bank** (`Bank`): the line with the sentence about the day and a single button stays put while scrolling. The button is called "Customize", or "Back to now" when a day or hour is chosen. With a large font "Back to now" moves to a row of its own; in landscape orientation the lake gives up height so that the line stays visible.
- **Selection:** a day or an hour changes the light and weather of the whole picture. A day is shown at the hour that gives it its name, in daylight if possible; the large number is then its high. "Back to now" or the Back button returns.
- **Steps** (`Ledge`): 17 % of the next brighter color, blades of grass as the upper edge, dissolved at the bottom. The dotted lines lie at every fifth degree; vertical ones separate the days, denser where a week begins. Rain and snow hang from a continuous line, with the amount and a drop or flake below.
- **Second week:** from the eighth day on, dithered paler day by day. This hints at the uncertainty; it is not a measured range.

## Words

- Name, picture and sentence of a day must not contradict each other. "At night" means midnight to 6 am; rain on a dark winter evening is not rain at night. If something else falls than the name says, it is added: "rain, snow 5 cm".
- After twelve noon the sentence for today reaches to the next morning.
- Single drops below 0.15 liters are not worth mentioning, unless together they make a rainy day.

## Data

- The page fetches its own data only while it is open, at most every 15 minutes, also if it stays open; in doing so it refreshes the widget's data too. Stored as `outlook_…json`. The widget still fetches only three days.
- Without a network the page shows the last state, otherwise the three days of the widget, otherwise a calm lake with a note.
- Some of the specifically chosen weather services reach only one week; after that the general forecast of Open-Meteo steps in.

## Still open

Weather warnings, rain radar, places without a widget of their own, use entirely without a widget.
