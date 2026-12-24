# Technik-Test: bewegtes Widget auf One UI

23.12.2026, Android 17, One UI Launcher 18.0.07. Je Lage 8 s. CPU in Ticks (100 Ticks = 1 s eines Kerns), nur Launcher-Prozess.

| Lage | Klassisch (ProgressBar, 150 ms je Bild) | Remote Compose, direkt (Ziel 10 fps) |
|---|---|---|
| sichtbar | 53-64 Bilder, 16-18 Ticks | 62-73 Bilder, 12-18 Ticks |
| eine Seite weiter | 0-1 Bilder, **11-16 Ticks** | 0 Bilder, **0 Ticks** |
| zwei Seiten weiter | 1 Bild, 15 Ticks (davon 8 im Hauptthread) | nicht getrennt gemessen |
| andere App offen | nicht getrennt gemessen | 0 Bilder, 0 Ticks |
| Bildschirm aus | nicht gemessen | 0 Bilder, 1 Tick (nicht vom Widget) |
| Vergleich ohne Bewegung | 0-1 Bilder, 0-6 Ticks | 0-1 Bilder, 0-6 Ticks |

**Entscheidung:** Remote Compose, direkt. Klassisch fällt durch, weil es unsichtbar weiterrechnet.

- 10 Aktualisierungen nacheinander kamen an (direkt), verschachtelt 3. Direkt übernimmt außerdem die runden Ecken des Systems.
- Schieben im Widget blättert die Homescreen-Seite um. Antippen funktioniert.
- Die Bildrate schwankt sichtbar. Die Szenenzeit muss deshalb in feste Schritte gerastert werden (Richtwert 150 ms).
- Offen: Verhalten nach Neustart, Akku über einen ganzen Tag, andere Geräte. Wird mit dem echten Widget geprüft.
- Messwerkzeuge: `tools/measure-launcher.sh`, `tools/launcher-threads.sh`.

## Echtes Widget auf demselben Handy

| Lage | Bilder in 8 s | CPU-Ticks in 8 s |
|---|---|---|
| sichtbar | 82 | 25 |
| eine Seite weiter | 0 | 0 |
| andere App offen, bewegt | 0 | 0-1 |
| andere App offen, Standbild | 0 | 0 |

- Ein Szenenpixel ist auf dem Bildschirm genau 5 x 5 Pixel. One UI verkleinert Widgets (`hsResizeRatio` 0,8), das wird eingerechnet.
- Der Launcher zeichnet im Mittel höchstens 10-mal je Sekunde. Mit 14 gewünschten Bildern wechselte die Szene abwechselnd nach 100 und 200 ms. Deshalb jetzt ein Takt von 200 ms, also genau zwei Bilder je Takt (7 Bilder je Sekunde ergaben 158 ms und gelegentlich einen übersprungenen Schritt).
- Ungenaue Wecker kamen nach fast einer Minute noch nicht an, erlaubt sind 10. Deshalb genaue Wecker ohne Wecken des Handys.
- Neu zeichnen dauert 0,7 bis 1,6 s in der optimierten Fassung, das Dokument ist 11 bis 90 KB groß.

## Android 16 (36.0) im Emulator, Fassung 1.0

| Lage | Bilder in 6 s | CPU-Ticks in 6 s |
|---|---|---|
| sichtbar | 182 | 43 |
| Seite davor und danach | 0 | 19 und 1 |
| andere App offen | 0 | 0 |

- Diese Stufe kennt keine Begrenzung der Bildrate und zeichnet 30-mal je Sekunde, aber nur, solange das Widget zu sehen ist.
- Geprüft: hinzufügen, Ort suchen, zwei Widgets, feste Farben, Neustart, Flugmodus, beschädigter Zwischenspeicher, kein Standort, alle Widgets entfernt (kein Wecker bleibt zurück). Kein Absturz.

## Fassung 1.1 im Emulator, Android 16 (36.0)

- Update von 1.0: Ort und Einstellungen bleiben, auch ausgeschaltete Balken.
- Android 16.0 kennt für Text keine Grundlinie und zentriert ihn. Die App misst deshalb jeden Text selbst. In 1.0 saßen dort alle Texte eine halbe Zeichenhöhe zu tief.
- Geprüft: alle Leisten auf dem Startbildschirm, Wechsel über Mitternacht, Fahrenheit, gefühlte Temperatur. Kein Absturz.

### Android 17 (37.0)

- Update von 1.0 mit eingerichtetem Widget, Zeichen neben dem Ort, links und mit Mengen, gefühlte Temperatur an beiden Plätzen, Einstellungsseite. Kein Absturz.
- Regenmenge und Böen stimmen mit einer eigenen Abfrage bei Open-Meteo überein.
- Rechenzeit je Bild am PC: 252 ms, vor den Zeichen 253 ms (Median aus 40 Bildern).

| Lage (Emulator, 7 s) | Bilder | Rechenzeit Startbildschirm | Rechenzeit App |
|---|---|---|---|
| sichtbar, 1.0 mit einfacher Leiste | 71 | 0,19 s | 0 |
| sichtbar, 1.1 mit allen Angaben | 71 | 0,24 s | 0,01 s |
| eine Seite weiter, andere App, Bildschirm aus | 0 | 0 | 0 |

## Fassung 1.2 im Emulator, Android 17 (37.0)

- Update von 1.1, Einstellungsseite mit Zoom, Beispiel bei trockenem Wetter, Regenstreifen, alle Leisten, Größen XS und XL auf dem Startbildschirm. Kein Absturz.
- Regengrafik mit 12 Stunden, 20 Stunden und ganzem Tag: Mengen stehen unter ihrem Streifen, auch am Rand, und stimmen mit dem Zeichen oben überein.

## Fassung 1.3 im Emulator, Android 16 (36.0) und 17 (37.0)

- **Doppeltes Zeichnen beseitigt.** Der Abspieler im Startbildschirm bestellt bei jedem Bild das nächste, ohne ein schon bestelltes zu streichen. Nach jeder Aktualisierung eines sichtbaren Widgets liefen deshalb zwei Bildfolgen nebeneinander, bis man die Seite wechselte oder den Bildschirm ausschaltete. Das war seit 1.0 so.
- Ab Android 16.1 sagt das Dokument jetzt selbst, wann das nächste Bild fällig ist (`slowClock`): nach 200 ms, nach dem fünften Bild erst zum nächsten vollen Sekundenschlag. Dort fallen überzählige Folgen nach wenigen Sekunden wieder zusammen. Die Zeit kommt aus `TIME_FROM_NOW_HR`; die Abfrage in Sekunden oder Minuten würde selbst dauernd neue Bilder verlangen.
- Android 16.0 kennt keine Obergrenze für Bilder je Sekunde und zeichnet wie bisher, rund 30 je Sekunde.

| Lage (Android 17, Regen, 8 s) | Bilder | CPU-Ticks Startbildschirm |
|---|---|---|
| 1.2 sichtbar | 83 | 95 |
| 1.2 sichtbar, nach einer Aktualisierung | 167 | 251 |
| 1.3 sichtbar, auch nach Aktualisierungen | 38 bis 41 | 39 bis 50 |
| eine Seite weiter, Bildschirm aus | 0 | 0 |

- Stundenwechsel um 5:00 Uhr: drei Sekunden später neu gezeichnet. „Das Bild bewegt sich“ aus: 0 Bilder, 0 Ticks.
- In einer Bildschirmaufnahme erscheint jeder Schritt genau einmal, fünf je Sekunde.
- Die App steht still, sobald sie nicht zu sehen ist, auch beim Abspielen eines Tages und beim Rundgang: 0 Ticks in 8 s.
- Geprüft: Update von 1.2, Einrichtung mit und ohne Standort, verweigerter und dauerhaft gesperrter Standort, Standort aus, Drehen in jedem Schritt, Schrift 85 % bis 200 %, kleines Fenster, Querformat, drei Widgets, flach und schmal, Zeitzone, Energiesparen, ohne Animationen, Neustart, Mitternacht. Kein Absturz.
- Nicht geprüft: echtes Handy mit One UI.

### Zweite Prüfung, Android 16.0, 16.1, 17.0 und 17.1

- **Nur Befehle von 16.0 verwenden.** Android füllt die Tabelle der Befehle, die mit 16.1 dazukamen (`Operations.sMapV7Widgets`, darunter `wakeIn`), beim ersten Dokument und ohne Schutz vor gleichzeitigem Lesen. Startet der Startbildschirm neu und liest zwei Dokumente zugleich, fehlt ein Teil davon bis zum nächsten Neustart: „Widget kann nicht geladen werden“. Gesehen einmal auf 16.1, in 17.1 steht derselbe Code. Alle Befehle eines echten Dokuments liegen jetzt in der immer vollständigen Grundtabelle (ausgelesen und verglichen). Danach 27 Neustarts des Startbildschirms auf 16.1, 17.0 und 17.1 ohne Ausfall.
- **TalkBack.** Ein `onClick` im Dokument lässt auf 16.1 den Startbildschirm abstürzen, sobald TalkBack das Widget erreicht („Callbacks must add text …“). Bis 16 ist das Widget deshalb über `addClickArea` antippbar, ab 17 über `onClick` mit Beschreibung. Auf allen vier Versionen wird das Wetter vorgelesen und das Widget per Doppeltipp geöffnet.
- TalkBack reagiert nicht auf `input tap`, sondern nur auf Berührungen über `/dev/input` (`sendevent`).
- **Standort.** Vorher bis über 14 s bis zur nächsten Seite, jetzt 1 s mit bekanntem Standort, unter 8 s, wenn das Handy keinen neuen findet.
- 4.400 zufällige Eingaben in der App: kein Absturz.

### Was im Hintergrund läuft (17.0)

- Kein Dienst, kein Wachhalter (`dumpsys activity services`, `dumpsys power`); nach dem Schließen friert Android die App ein.
- Zwei Dinge bleiben: ein Abruf in der gewählten Häufigkeit (WorkManager, nur mit Netz, Zeitpunkt wählt Android) und ein Wecker je Viertelstunde, der das Bild neu zeichnet. Er weckt das Handy nie (`RTC` ohne Wakeup).
- Schlafendes Handy (Bildschirm aus, Doze) über 11 Minuten mit einem fälligen Wecker: 0 Rechenzeit, 0 Bilder. Zwei Sekunden nach dem Aufwecken war das Widget neu gezeichnet.
- Ein neues Bild kostet im Emulator 0,62 s Rechenzeit statt 1,02 s: Himmel, Berg und Wald werden für alle 40 Einzelbilder nur einmal gemalt, bei Sternenhimmel achtmal (`Backdrop`). `BackdropTest` vergleicht das Ergebnis Pixel für Pixel mit dem langen Weg.
- Sichtbares Widget unverändert: 36 Bilder in 8 s, auf der Nachbarseite 0.

## Fassung 1.4 im Emulator, Android 16.0 und 17.0

| Lage (8 s) | Bilder | CPU-Ticks Startbildschirm |
|---|---|---|
| 17.0 sichtbar, bedeckt | 35 | 13 |
| 17.0, „Das Bild bewegt sich“ aus | 0 | 0 |
| 17.0, eine Seite weiter | 0 | 0 |
| 16.0 sichtbar | 249 | 88 |
| 16.0, eine Seite weiter | 0 | 1 |

- Update von 1.3 auf 17.0: Widget und Einstellungen bleiben. Frische Einrichtung auf 16.0. Sechs Neustarts des Startbildschirms auf 16.0 ohne Ausfall.
- Stehengebliebenes Widget: App angehalten (`kill -STOP`), Uhr 75 Minuten vor. Aus „jetzt“ wird „12 Uhr“, bewegt und unbewegt. Danach zeichnet die App sofort neu.
- Rundgang: zehn Szenen in 50 Sekunden, Tippen führt weiter, Beenden kehrt zum eigenen Widget zurück.
- Nicht geprüft: echtes Handy mit One UI, TalkBack im Rundgang.

## Fassung 1.6 im Emulator, Android 16.0

- Alte und neue Fassung abwechselnd, dasselbe Widget, ausgelasteter PC (8 s, CPU-Ticks Startbildschirm): 1.5.10 mit 479 und 362, 1.6 mit 496 und 348. Kein Unterschied. Eine Seite weiter: 0 Bilder, 0 Ticks. App zu: 0 Ticks.
- Update von 1.5.10: alle gespeicherten Einstellungen bleiben gleich.
- Sprachen: Deutsch, Englisch (USA, Großbritannien) und Spanisch. Spanisch hat englische Wörter, aber eigene Daten, Zahlen und Einheiten.
- Wetterseite: Schrift 200 %, Querformat, Drehen behält die Stelle, Flugmodus, Standort verboten und ausgeschaltet, Wechsel des Wetterdienstes. Über die volle Minute regnet es ohne Unterbrechung weiter.
- 900 zufällige Eingaben: kein Absturz.
- Durchsicht des ganzen Codes durch sechs Prüfer, jeder Fund einzeln gegengeprüft: 53 bestätigt. Die Änderungen wurden danach noch einmal gegengelesen.
- Nicht geprüft: echtes Handy mit One UI, TalkBack auf der Wetterseite von Hand, andere Schriften als die lateinische.
