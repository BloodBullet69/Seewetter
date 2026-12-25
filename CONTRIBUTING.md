# Helping with Seewetter

Bug reports, translations and ideas are welcome. For anything larger, please open an issue first, so that nobody works for nothing.

## Translations

These steps are for the Android app. The words of the Windows program are in its code; for those, an issue with the better wording is enough.

1. Copy `app/src/main/res/values/strings.xml` to `app/src/main/res/values-xx/strings.xml`, or correct a file that exists. All but English, German and Arabic were translated with AI, so corrections by native speakers help a lot.
2. The comments in the English file tell what the placeholders mean and where there is little room.
3. Build the app and look at the settings, the weather page and the widget. Buttons and chips are the first places where long words are cut.

The app finds a new language by itself, also for the list under **Customize > More settings**. The picture in the widget list of the launcher is optional; without one of its own a language shows the English one. It is drawn with `SEEWETTER_WORDS=<path to strings.xml> preview/build/install/preview/bin/preview <folder> 3 widget`.

## Code

- JDK 17 and the Android SDK, see [README](README.md#build). `./gradlew :scene:test :weather:test` must pass.
- `scene` and `weather` are plain Kotlin and know nothing of Android. Without the app around them they speak German, which is why the tests expect German words.
- Four colors per picture, whole pixels, everything in the raster. Animals and weather follow date, hour and forecast; nothing appears without a reason.
- The widget may only use operations that Android 16.0 knows, see [docs/widget-notes.md](docs/widget-notes.md).
- The lake for Windows is in [windows](windows/README.md#for-developers). It uses `scene` and `weather` too, so a change there reaches both; the pictures of the widget are held by a test.
