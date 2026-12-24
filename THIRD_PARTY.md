# Data, design and libraries by others

The MIT license in [LICENSE](LICENSE) covers the code of this project. The following belongs to others.

## Design

The look of the lake, its colors and the bars of the day are inspired by [Pixel weather](https://chatcn.dev/docs/components/pixel-weather) by [Aaditya Chowdhury](https://x.com/AadiChowdhury7). All code and all pictures here were made from scratch; nothing of his component is included. Most of the color palettes were measured from the video in which he presented the design. His component has a [license of its own](https://chatcn.dev/docs/license).

## Weather data

[Weather data by Open-Meteo.com](https://open-meteo.com/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The app fetches it on the phone and changes it: values are rounded, converted, summed up over hours and days, put into words and, if chosen, averaged over several services.

The free API of Open-Meteo is for **non-commercial use only**, with a limit of calls per day. Whoever wants to earn money with a version of this app, with subscriptions or advertising for example, needs [a plan of theirs](https://open-meteo.com/en/pricing). See their [terms](https://open-meteo.com/en/terms) and [licence](https://open-meteo.com/en/licence).

Open-Meteo builds on open data of the national weather services. Those that can be chosen in the app:

| Source | License |
|---|---|
| [Deutscher Wetterdienst](https://www.dwd.de/) (DWD) | CC BY 4.0 |
| [ECMWF](https://www.ecmwf.int/) | CC BY 4.0 |
| [UK Met Office](https://www.metoffice.gov.uk/) | CC BY-SA 4.0 |

With "Automatic" Open-Meteo picks the best model for the place, among others from NOAA, Météo-France, Environment Canada, JMA, MET Norway, KNMI, DMI, BOM, CMA, MeteoSwiss and ItaliaMeteo. The full list with all licenses is on [their page](https://open-meteo.com/en/licence).

The search for places uses Open-Meteo, too, with names from [GeoNames](https://www.geonames.org/) (CC BY 4.0).

The recorded answers in `weather/src/test/resources` are such data and keep these licenses. `berlin-15-together.json` contains data of the UK Met Office and is therefore under CC BY-SA 4.0.

## Libraries

| Library | License |
|---|---|
| AndroidX, Jetpack Compose, Material 3, WorkManager, Remote Compose | Apache 2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | Apache 2.0 |
| JUnit (tests only) | EPL 2.0 |
