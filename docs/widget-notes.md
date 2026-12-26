# Notes on an animated widget with Remote Compose

What we learned building a moving Home screen widget, for Android 16.0 to 17. Measurements come from a Samsung phone with One UI 18 on Android 17, and from the emulator.

## Remote Compose against the classic widget

The classic route animates with an indeterminate `ProgressBar` that cycles through bitmaps (150 ms per frame here). Remote Compose sends the launcher a document that it draws and animates itself. First test on the phone, launcher process only, 8 s per state, CPU in ticks (100 ticks = 1 s of one core):

| State | Classic | Remote Compose |
|---|---|---|
| visible | 53-64 frames, 16-18 ticks | 62-73 frames, 12-18 ticks |
| one page away | 0-1 frames, **11-16 ticks** | 0 frames, **0 ticks** |
| screen off | not measured | 0 frames, 1 tick (not from the widget) |

We chose Remote Compose because the classic widget keeps computing while nobody can see it. The Remote Compose widget also gets the system's rounded corners, updates arrive reliably, and taps work. Swiping on the widget turns the Home screen page.

- The frame rate varies, so quantize the scene time into fixed steps.
- The launcher on this phone draws at most about 10 times a second. A tick that is not a multiple of its interval alternates visibly; we use 200 ms.
- One UI scales widgets down (`hsResizeRatio`, 0.8). Take it into account if one scene pixel should cover whole screen pixels.
- Redrawing a document took 0.7 to 1.6 s on the phone (optimized build); a document is 11 to 90 KB.

## What differs between 16.0, 16.1 and 17

- **16.0** has no frame rate limit (about 30 frames per second while visible) and its header has no frame rate tag and no content description; the description goes into the root instead. Text cannot be anchored at its baseline, only centered, so measure every string yourself (`WidgetDocument`).
- **16.1 and later** honor a desired frame rate. But the player requests the next frame without cancelling one already requested, so after an update of a visible widget two series of frames can run side by side (we measured 167 frames instead of 83 in 8 s). `slowClock` asks for each frame explicitly, so stray series fall into step within a second. It reads `TIME_FROM_NOW_HR`; asking in seconds or minutes would itself request constant redraws.
- **Use only operations from the 16.0 base table**, on every version. The launcher fills the table of operations added in 16.1 (`Operations.sMapV7Widgets`, including `wakeIn`) on the first document, without protection against concurrent reads. If it restarts and reads two documents at once, some operations are missing until the next restart and the widget shows an error. Seen once on 16.1; 17.1 has the same code. After restricting the document to base operations, 27 launcher restarts on 16.1, 17.0 and 17.1 had no failure.
- **One UI on Android 16** is reported to ignore a `RemoteViews` made of nothing but `DrawInstructions` ("skip updateAppWidget by old remoteView"), so the widget would say "loading" for good. The report comes from [another project](https://github.com/oss96/Days-Remaining/pull/9); we have not been able to check it on such a phone. Up to API 36 the picture is therefore put into an ordinary `FrameLayout` (`Painter.framed`). From Android 17 on the picture stays bare, because the platform may refuse a nested one there.
- **TalkBack:** an `onClick` in the document crashes the launcher on 16.1 as soon as TalkBack reaches the widget ("Callbacks must add text …"). Up to Android 16 we use `addClickArea` (made larger than the widget, so the frame developer devices draw around it stays out of sight), from 17 `onClick` with semantics. Either way the weather is read out and a double tap opens the app. TalkBack ignores `input tap`; test with touches through `sendevent`.

## Staying fresh without waking the phone

The app runs no service and holds no wake lock. Two things remain: a WorkManager fetch (network required, Android picks the moment) and one alarm per quarter hour to redraw. The alarm is exact (`USE_EXACT_ALARM`) because inexact ones arrived far too late, and uses `RTC` without wakeup. In 11 minutes of Doze with an alarm due: 0 CPU, 0 frames; the widget was redrawn two seconds after waking. If exact alarms are not allowed, a 10-minute window is used.

A widget that is never redrawn should not pretend to be current: the document itself replaces the label "now" with the hour once it is 1.4 hours old.

## Frames and CPU today

Emulator, 8 s, launcher CPU ticks. Compare rows within one setup only.

| State | Frames | Ticks |
|---|---|---|
| 17.0, visible | 35-41 | 13-50 |
| 17.0, animation switched off | 0 | 0 |
| 16.0, visible | 249 | 88 |
| one page away, or screen off | 0 | 0-1 |

Painting sky, mountain and forest once for all 40 animation frames (`Backdrop`; eight times under a starry sky) cut a new picture from 1.02 to 0.62 s of CPU time. `BackdropTest` compares the result pixel by pixel with the long way.

## Never tested

- Battery use over a whole day.
- Launchers other than One UI and the emulator's. The real phone measurements date from early builds; later versions were checked mainly in the emulator.
- TalkBack on the weather page by hand, or during the tour.
- Scripts other than Latin and Arabic. Arabic was checked in the emulator with Android 16, without a native speaker.
