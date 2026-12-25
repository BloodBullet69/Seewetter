<p align="center">
  <img src="docs/images/lake.webp" width="100%" alt="The lake in pixel art, moving through the year: spring morning, rain, rainbow, summer evening, night, Christmas and fog">
</p>

<p align="center">
  A living pixel lake for your Android home screen.<br>One look, and you know what the weather is like.
</p>

<h3 align="center">
  <a href="https://github.com/BloodBullet69/Seewetter/releases/latest">Download for Android 16 and newer</a>
</h3>

<p align="center">
  A free widget. No account, no ads.
</p>

<p align="center">
  <a href="https://github.com/BloodBullet69/Seewetter/releases/tag/windows-v0.1"><b>Download for Windows 11</b></a> (early version)<br>New: the same lake as a live wallpaper.
</p>

https://github.com/user-attachments/assets/ac91cc83-ff25-4291-b1e6-3a9a180d80af

*Seewetter* is German for "lake weather". The lake follows the light of the hour, clouds, rain, snow and fog, the season and the real phase of the moon.

<p align="center">
  <img src="docs/images/phones.png" width="100%" alt="Three phones: widgets on the home screen, the weather page with a sunny Sunday, and the settings in which every part of the widget can be tapped">
</p>

## One lake, your weather

<img src="docs/images/weather.png" width="100%" alt="The same lake in eight kinds of weather: clear morning, sunny noon, thunderstorm, sun after rain, sunset, fog, snow and a full moon at Christmas">

- **Widget** in any size, from just the picture to temperatures and rain hour by hour.
- **Weather page** with the next hours, 7 and 14 days. Tap a day or an hour, and the whole lake shows its weather.
- **Yours**: tap the widget to open the app, choose **Customize**, then tap the part you want to change. Everything can be switched on and off, and a slider says how lively the lake is.
- **Easy on the battery**: the widget moves only while you can see it. No service runs in the background, and you choose how often the weather is fetched.
- **International**: English, German, Spanish, French, Italian, Portuguese, Dutch, Polish and Arabic. Language, clock and units follow the phone, or you choose them yourself.

<img src="docs/images/sizes.png" width="100%" alt="Five widgets of different sizes, each with the weather of another place">

## Life at the lake

<img src="docs/images/life.png" width="100%" alt="Details from the picture: a deer in the fog, a hot-air balloon, ducks with ducklings, a shooting star, migrating geese and a Christmas tree">

Deer come out of the fog, ducks bring their ducklings, geese leave in autumn. There is a rainbow when sun and rain meet, and a Christmas tree in December. All of it follows from date, hour and weather, and it is rare enough to be a surprise.

## The same lake on Windows

**[Download for Windows 11](https://github.com/BloodBullet69/Seewetter/releases/tag/windows-v0.1)** (early version). The [first steps](windows/README.md#install) help you to start it.

<img src="docs/images/windows.png" width="100%" alt="The lake at sunset as the wallpaper of two monitors, behind the desktop icons; temperature and the coming hours are on the main one">

The lake now also lives on the PC, behind the icons of your desktop. It is not a film: the picture is drawn anew five times a second, from the hour, the weather and the season at the place you choose.

- **On every screen.** Temperature and the coming hours are on the main one, and you move them to where you want them.
- **It rests** when windows cover it, during full-screen games and while the PC is locked.
- **Your own wallpaper stays as it is.** Quit Seewetter, and you see it again.

This is an early version, tried on one PC so far. It is not signed, so Windows will probably warn you at the first start; the [first steps](windows/README.md#install) say what that means and how to go on. A Windows update may stop the lake from showing one day.

## Install

This is for the Android app. For a PC, see [Seewetter for Windows](windows/README.md#install).

1. On your phone, open the [latest release](https://github.com/BloodBullet69/Seewetter/releases/latest), scroll to **Assets** and tap the file ending in **.apk** (not "Source code"). You need Android 16 or newer; on a Samsung phone, Settings > About phone > Software information tells you.
2. Open the downloaded file. If the phone says that it cannot install unknown apps from this source, tap **Settings**, turn on **Allow from this source**, go back and tap **Install**. If a Samsung phone stops it with *Auto Blocker*, that is because Seewetter does not come from an app store: turn Auto Blocker off under Settings > Security and privacy, install, then turn it on again.
3. Open Seewetter, tap **Add to home screen** and answer three short questions.

**Update:** Seewetter does not update itself. Download the new APK and open it; widgets and settings stay.

**Change the size:** press and hold the widget, then drag its edge.

**The widget stopped updating?** On Samsung: Settings > Battery > Background usage limits > Never sleeping apps > add Seewetter. **Anything else:** please [open an issue](https://github.com/BloodBullet69/Seewetter/issues/new/choose).

Deutsche Anleitung: [ANLEITUNG.md](ANLEITUNG.md)

## Privacy

No account, no ads, no tracking.

**On Android,** two things are sent to Open-Meteo: your approximate position, and what you type into the place search. If the widget follows you, Android's location service is asked for the name of the place. Everything else stays on your phone.

**Permissions on Android:** *Location* (approximate, optional) for the weather where you are; you can choose a place by name instead. *Allow all the time* only if the widget should follow you while the app is closed. *Internet* to fetch the weather. *Alarms* so that the picture keeps up with the clock; they never wake the phone.

**On Windows,** Open-Meteo gets the position of the place you choose, rounded to about a kilometer, and what you type into the place search, with your language. The program does not ask Windows where you are. Everything else stays on your PC.

## For developers

### Build

For the Android app you need JDK 17 and the Android SDK. Put its path into `local.properties` (`sdk.dir=...`) or set `ANDROID_HOME`.

```
./gradlew :scene:test :weather:test
./gradlew :app:assembleRelease -Pdesk
```

`-Pdesk` signs with the debug key of your computer; without it the APK is unsigned. You find it in `app/build/outputs/apk/release/`. Android will not install it over the released app, because the signature differs: uninstall that one first.

| Module | What it is |
|---|---|
| `scene` | Draws the lake. Plain Kotlin without Android, four colors per picture. |
| `weather` | Fetches the forecast from Open-Meteo and makes sense of it. |
| `app` | The widget, the weather page and the settings. The widget is a Remote Compose document that the launcher plays by itself. |
| `windows` | The lake for the Windows desktop, with the same `scene` and `weather`. It is built on its own, see [windows](windows/README.md#for-developers). |
| `preview` | Renders pictures on the computer: `./gradlew :preview:installDist`, then `preview/build/install/preview/bin/preview <folder> [scale] [widget]`. |

How the lake decides what to show is written down in [docs/scene.md](docs/scene.md), the rest in [docs](docs): [weather page](docs/weather-page.md), [weather sources](docs/weather-sources.md) compared with measurements, and [notes on the widget](docs/widget-notes.md) in Remote Compose. How to help: [CONTRIBUTING.md](CONTRIBUTING.md).

### Another language

For the Android app, copy `app/src/main/res/values/strings.xml` to `values-xx` (`values-sv` for Swedish, for example) and translate it; the app then offers the language by itself. Right-to-left scripts work, too; the letters of Asian languages have not been tested yet. The Windows program has its words in its code; for a new language there, please open an issue first.

Arabic was translated by [Hussain96o](https://github.com/Hussain96o). All other languages but English and German were translated with AI. If something sounds odd in yours, corrections are very welcome.

## License

The code is under the [MIT license](LICENSE). Weather data, design and libraries by others are listed in [THIRD_PARTY.md](THIRD_PARTY.md).

[Weather data by Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0), free for non-commercial use.

---

**Design** inspired by [Pixel weather](https://chatcn.dev/docs/components/pixel-weather) by [Aaditya Chowdhury](https://x.com/AadiChowdhury7). Here is his [original post on X](https://x.com/AadiChowdhury7/status/2135593746108387464). Thank you!

**Made with AI.** [BloodBullet69](https://github.com/BloodBullet69) had the idea, made the decisions and tried it on a real phone and a real PC. The code, the texts and this page were written with Claude, an AI by Anthropic. The pictures do not come from an image generator: the code of this project draws the lake pixel by pixel. There may still be mistakes. If you find one, please [open an issue](https://github.com/BloodBullet69/Seewetter/issues/new/choose).
