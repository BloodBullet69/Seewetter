# Wetterseite

Der Wetterteil der App hat eine eigene, interne Zählung (`WEATHER_VERSION`), unabhängig von der Fassung der App.

| Fassung | Inhalt |
|---|---|
| 0.0.1 | Entwurf: der See als ganzer Bildschirm, alles steht auf der Wiese |
| 0.0.2 | Vorhersage über 15 Tage, Tage auf einen Blick, ein Satz zum Regen (`Outlook`) |
| 0.0.5 | Seite in der App: See, Stunden, Tage, zweite Woche, Einzelheiten |
| 0.0.7 | Jede Übersicht auf einer eigenen Stufe der Wiese, feine gepunktete Linien |
| 0.1 | Große Schrift, Querformat, ohne Netz, Vorleser, Tests |
| 0.2 | Wischen über den See blättert durch die Tage, rollende Zahl, Tage bei Tageslicht, klarere Sätze, halbe Sonnen, Werte für den ganzen Tag, Schnee in Zentimetern, ruhiger Start, neue Daten bei offener Seite |
| 0.3 | Feste Zeile am Ufer mit Satz und Knopf, 7 und 14 Tage mit Datum, kräftigeres Raster, Mengen hängen an einer Linie, alle Sprachen und Einheiten |

## Aufbau

- **Bild** (`Lakeside`): derselbe Zeichner wie im Widget, so breit wie der Bildschirm. Farben, Tiere und Schrift kommen vom Widget. Die Zahl liegt auf einer eigenen Ebene, damit sie stehen bleibt, wenn der See nach oben rückt.
- **Schieben:** Der See folgt, bis der Gipfel unter der Schrift ankommt. Danach verschwindet der Rest unter dem Ufer und löst sich dort im Raster auf.
- **Ufer** (`Bank`): Die Zeile mit dem Satz zum Tag und einem einzigen Knopf bleibt beim Schieben stehen. Der Knopf heißt „Einstellen“, bei gewähltem Tag „Zurück zu jetzt“. Bei großer Schrift rückt „Zurück zu jetzt“ in eine eigene Zeile, im Querformat gibt der See Höhe ab, damit sie sichtbar bleibt.
- **Auswahl:** Ein Tag oder eine Stunde ändert Licht und Wetter des ganzen Bildes. Ein Tag wird in der Stunde gezeigt, die ihm den Namen gibt, möglichst bei Tageslicht; die große Zahl ist dann sein Höchstwert. „Zurück zu jetzt“ oder die Zurück-Taste.
- **Stufen** (`Ledge`): 17 % der nächsthelleren Farbe, Grashalme als Oberkante, unten aufgelöst. Die gepunkteten Linien liegen bei jedem fünften Grad, senkrecht trennen sie die Tage, dichter am Wochenbeginn. Regen und Schnee hängen an einer durchgehenden Linie, darunter steht die Menge mit Tropfen oder Flocke.
- **Zweite Woche:** ab dem achten Tag, Tag für Tag blasser gerastert. Das ist ein Hinweis auf die Unsicherheit, keine gemessene Spanne.

## Worte

- Name, Bild und Satz eines Tages dürfen sich nicht widersprechen. „Nachts“ heißt überall 23 bis 6 Uhr; Regen am dunklen Winterabend ist keiner in der Nacht. Fällt etwas anderes, als der Name sagt, steht es dabei: „Regen, Schnee 5 cm“.
- Nach zwölf Uhr mittags reicht der Satz für heute bis zum nächsten Morgen.
- Einzelne Tropfen unter 0,15 L sind keine Rede wert, außer sie machen zusammen einen Regentag.

## Daten

- Eigener Abruf nur bei offener Seite, höchstens alle 15 Minuten, auch wenn sie offen bleibt; dabei erneuert sie die Daten des Widgets mit. Gespeichert als `outlook_…json`. Das Widget holt weiter nur drei Tage.
- Ohne Netz zeigt die Seite den letzten Stand, sonst die drei Tage des Widgets, sonst einen ruhigen See mit Hinweis.
- Die eigens gewählten Wetterdienste reichen teils nur eine Woche; danach springt die allgemeine Vorhersage von Open-Meteo ein.

## Noch offen

Wetterwarnungen, Regenradar, Orte ohne eigenes Widget, Nutzung ganz ohne Widget.
