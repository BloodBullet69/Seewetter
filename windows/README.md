# Seewetter for Windows

The lake of [Seewetter](../README.md) as a live wallpaper for your PC: the hour, the weather and the season at your place, behind the icons of your desktop. It is free. Looking for the Android app? [It is here](https://github.com/BloodBullet69/Seewetter/releases/latest).

<img src="../docs/images/windows.png" width="100%" alt="The lake at sunset as the wallpaper of two monitors, behind the desktop icons; temperature and the coming hours are on the main one">

**This is an early version.** So far it has been tried on one PC with Windows 11. [What to expect](#what-to-expect) says what that means.

## Install

You need a PC with Windows 11, and the internet for the weather.

1. Open the [early version for Windows](https://github.com/BloodBullet69/Seewetter/releases/tag/windows-v0.1), scroll to **Assets** and download **Seewetter-windows-0.1.zip** (not "Source code").
2. Right-click the file, choose **Extract All** and pick a folder that can stay. The files in it belong together. There is no installer.
3. Start **seewetter.exe** in that folder. Windows may show it just as *seewetter*. It will probably warn you now, see below.
4. The settings open. Type the name of your place, not a postcode, and choose it from the list. The lake is then on your desktop.

### The warning from Windows

Windows will probably say *Windows protected your PC* and name an unknown publisher. The program is not signed: it has no certificate that tells Windows who made it, so Windows cannot vouch for it. Whether you trust it is your decision.

- **To go on:** click **More info**, then **Run anyway**.
- **To look first:** all the code is here in this repository, and you can [build the program yourself](#for-developers).
- **Your browser** may hold the download back for the same reason. Its list of downloads then lets you keep the file.
- **If there is no way on,** *Smart App Control* is probably switched on. Please do not turn that protection off just for a lake.

## Use

<p align="center">
  <img src="../docs/images/windows-settings.png" width="560" alt="The settings: the desktop in small, on which temperature and hours can be moved, and below it place, hours, units, animals and more">
</p>

**To open the settings,** click the Seewetter icon beside the clock; it may be behind the small arrow there. Every change counts at once, and **Undo** takes it back.

- **Your desktop in small**: drag the temperature and the hours to where you want them. They are on the main screen; every other screen shows just the lake.
- **Hours**: the next 12 or 20, or none.
- **Animals and more**: how often something happens at the lake, from never to very often.
- **Pause during games**: the lake stops while a game fills the screen. This is on until you change it.
- **Start with Windows** is off until you change it.
- **Units and language** follow Windows, or you choose them yourself. There are eight languages.

**To pause or quit,** right-click the icon. Your own wallpaper is never changed; you see it again when Seewetter has quit.

**To update,** quit Seewetter, unpack the new zip into the same folder and replace the files. It does not update itself. Your settings stay.

## Remove

1. In the settings, switch off **Start with Windows**.
2. Right-click the icon beside the clock and choose **Quit**.
3. Delete the folder with the program.

Your settings and the last forecast stay in `%LOCALAPPDATA%\Seewetter` until you delete that folder, too.

## What to expect

**When it rests:** the picture is drawn anew five times a second while you can see it. It rests when windows cover it and while Windows saves battery; then there is a new picture only about once a minute. During full-screen games and while the PC is locked, nothing is drawn.

**What it takes,** measured on one PC (Windows 11, Ryzen 7, two monitors with 1440p and 4K):

| | Measured |
|---|---|
| Processor, while you see the lake | about 0.6 % of one core |
| Processor, while other windows cover it | about 0.01 % of one core |
| Memory | about 7 MB, in extreme weather up to about 12 MB for moments |

This is the program alone. What Windows and the graphics card need on top to show the picture has not been measured.

**What may break:** Windows has no official place for a program behind the desktop icons. After an update of Windows the lake may no longer show. If it ever makes trouble, quit it.

**Not tried yet:** Windows 10, laptops, graphics by Intel or AMD, very wide monitors. If you try one of them, please [tell us how it went](https://github.com/BloodBullet69/Seewetter/issues/new/choose), also if it simply works.

## Privacy

No account, no ads, no tracking. The program talks only to [Open-Meteo](https://open-meteo.com/), the weather service. It sends:

- what you type into the place search, already while you type, and your language;
- about once an hour, the position of the place you chose, rounded to about a kilometer.

As with every website, Open-Meteo also sees the internet address of your connection. The program does not ask Windows where you are. Everything else stays on your PC.

## For developers

`windows/build.sh` makes both programs and `lake.dll` and puts them into `windows/out`, with the licenses. It runs in Git Bash on Windows and needs Java, Kotlin/Native (in `KONAN_HOME` or `~/.konan`) and Rust with the target `x86_64-pc-windows-gnullvm`. `windows/build.sh test` runs the tests first; for those you also need the Android SDK, as in the [main README](../README.md#build).

| Folder | What it makes |
|---|---|
| `lake` | `lake.dll`: draws the lake and reads the forecast, from the same `scene` and `weather` as the Android app. Its functions are described in [lake.h](lake/lake.h). |
| `player` | `seewetter.exe`: shows the lake behind the icons and fetches the weather. [Notes](player/README.md) |
| `settings` | `seewetter-settings.exe`: the settings window. [Notes](settings/README.md) |

## License

The code is under the [MIT license](../LICENSE). Weather data, design and libraries by others are listed in [THIRD_PARTY.md](../THIRD_PARTY.md), the license texts of the libraries in [licenses.txt](settings/licenses.txt).

[Weather data by Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0), free for non-commercial use.

**Design** inspired by [Pixel weather](https://chatcn.dev/docs/components/pixel-weather) by [Aaditya Chowdhury](https://x.com/AadiChowdhury7). Here is his [original post on X](https://x.com/AadiChowdhury7/status/2135593746108387464). Thank you!
