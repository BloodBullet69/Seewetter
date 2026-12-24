# Seewetter

A living pixel lake for your Android home screen. It shows what the weather is like where you are: the light of the hour, clouds, rain, snow and fog, the season, the real phase of the moon, and now and then a visitor at the shore.

*Seewetter* is German for "lake weather".

<!-- Screenshots go here -->

## What it does

- **Widget** in any size, from just the picture to temperatures and rain hour by hour. Everything can be switched on and off.
- **Weather page**: the lake fills the screen, with the next hours, 7 and 14 days on its dark meadow. Tap a day or an hour and the whole lake shows its weather.
- **Life at the lake**: ducks, a heron, an owl, fireflies, shooting stars, a rainbow when sun and rain meet, a Christmas tree in December. Rare enough to be a surprise.
- **Easy on the battery**: the widget moves only while you can see it. There is no service in the background, only a regular look at the weather.
- **Private**: no account, no ads, no tracking. What is sent: your approximate position and what you type into the place search, to Open-Meteo; and if the widget follows you, the position to the location service of Android for the name of the place.
- **International**: dates, clock and units follow the phone. Texts are in English and German, and [another language is one file](#another-language).

## Install

You need a phone with Android 16 or newer. Download the APK from the releases of this repository, open it and allow the installation. Then open Seewetter and tap **Add to home screen**.

Eine deutsche Anleitung steht in [ANLEITUNG.md](ANLEITUNG.md).

## Build

You need JDK 17 and the Android SDK. Put its path into `local.properties` (`sdk.dir=...`) or set `ANDROID_HOME`.

```
./gradlew :scene:test :weather:test
./gradlew :app:assembleRelease -Pdesk
```

`-Pdesk` signs with the debug key of your computer. Without it the APK is unsigned.

| Module | What it is |
|---|---|
| `scene` | Draws the lake. Plain Kotlin without Android, four colors per picture. |
| `weather` | Fetches the forecast from Open-Meteo and makes sense of it. |
| `app` | The widget, the weather page and the settings. The widget is a Remote Compose document that the launcher plays by itself. |
| `preview` | Renders pictures on the computer: `./gradlew :preview:installDist`, then `preview/build/install/preview/bin/preview <folder> [scale] [widget]`. |

How the lake decides what to show, and what has been measured, is written down in [docs](docs) (in German).

## Another language

Copy `app/src/main/res/values/strings.xml` to `values-xx` (`values-es` for Spanish, for example) and translate it. That is all; days, dates, numbers and units already speak every language. Contributions are welcome.

## License

The code is under the [MIT license](LICENSE). Weather data, design and libraries by others are listed in [THIRD_PARTY.md](THIRD_PARTY.md).

[Weather data by Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0), free for non-commercial use.

---

Design inspired by [Pixel weather](https://chatcn.dev/docs/components/pixel-weather) by [Aaditya Chowdhury](https://x.com/AadiChowdhury7), who shared it for free. His [original post on X](https://x.com/AadiChowdhury7/status/2135593746108387464). Thank you!
