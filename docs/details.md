# Details der Szene und ihre Regeln

Nichts blinkt grundlos: `Household` und `Wildlife` entscheiden aus Uhrzeit, Datum, Temperatur, Wind und Wetter, `Details` und `Landscape` zeichnen nur.

| Detail | Wann |
|---|---|
| Kamin | je kälter, desto stärker; bei Frost und Schnee immer, ab etwa 16 °C aus; morgens frisch angeheizt |
| Rauch, Wolken, Regen, Schnee | folgen Windrichtung und Windstärke |
| Fenster | Lichter nach Tagesablauf, am Wochenende später; offen ab 21 °C, wenn es trocken ist |
| Wäsche | trocken, über 11 °C, tagsüber an manchen Tagen |
| Laterne am Steg | von der Dämmerung bis zum Morgen |
| Eis | wächst vom Ufer zur Mitte; das Boot liegt dann umgedreht auf dem Steg |
| Schneemann | solange Schnee liegt; schmilzt über 1 °C |
| Mond | echte Phase, danach auch Auf- und Untergang; ohne Mond ist die Milchstraße zu sehen |
| Orion, Sommerdreieck, Venus | nach Datum und Uhrzeit |
| Sternschnuppen | klare Nächte, deutlich häufiger um Perseiden und Geminiden |
| Regenbogen | Sonne und Regen zugleich, Sonne tief, gegenüber der Sonne |
| Fische | selten, öfter in der Dämmerung, kaum bei Kälte |
| Besucher: Vögel, Enten, Katze, Reiher, Hirsch, Eule, Fledermäuse, Zugvögel, Falter, Libelle, Flugzeug, Satellit | nach Jahreszeit, Tageszeit und Wetter, siehe unten |
| Glühwürmchen | warme, stille Nächte im Juni und Juli, etwa jede zweite |
| Heißluftballon | selten, an ruhigen, klaren Morgen und Abenden |
| Birke, Blumen, Seerosen, Wald | Blüte, Sommer, Herbstfärbung, kahl, verschneit |
| Christbaum | 1.12. bis 6.1. etwas höher als sonst, mit Lichterkette und Stern; er leuchtet, wenn es dunkel ist und jemand wach, vom 24. bis 26.12. Tag und Nacht |
| Kürbis, Feuerwerk | 25.10. bis 1.11., Neujahr ab Mitternacht |

**Ruhe:** Jedes Tier hat einen eigenen Zeitplan mit unterschiedlich langen Besuchen, die meisten fallen aus. Etwa drei von vier Blicken sind ruhig, zwei Besucher zugleich sind selten, drei die große Ausnahme. Was nicht zusammenpasst, trifft sich nicht. Menschen kommen nicht vor.

**Schalter** (`Preferences`): Häufigkeit (nie, selten, normal, oft) und jedes Detail einzeln. Das Wetter selbst ist immer zu sehen.

**Zeile unter dem Ort** (`Condition`): immer das Wetter, nie das Geschehen am See. Sonnenauf- und -untergang mit Uhrzeit, Feiertage als Zusatz, wenn die Zeile bis 26 Zeichen hat und neben der Zahl Platz findet. Zeigt ein Zeichen die Sonnenzeit schon, steht sie hier nicht noch einmal.

Dafür braucht der Wetterabruf zusätzlich Windgeschwindigkeit, Windrichtung, Schneehöhe und die Temperatur der letzten Tage (für das Eis).

## Stundenleiste

- **Nur Balken:** 24 Balken von 0 bis 23 Uhr, vergangene hell, kommende dunkel. Sonne, Mond oder Tropfen wandern mit der Zeit.
- **Einige Zahlen:** Temperatur alle paar Stunden auf dem Balken, Tiefst- und Höchstwert heller.
- **Alle Zahlen:** jede Stunde mit Temperatur. Wird es eng, entfällt das Gradzeichen, danach jede zweite Zahl.
- **Zeitraum:** die nächsten 12 oder 20 Stunden oder der ganze Tag. Helle Balken sind Tag, dunkle Nacht; nur in der einfachen Leiste ist hell, was schon vorbei ist. Reicht eine alte Vorhersage nicht mehr weit genug, erscheint der heutige Tag.
- **Jetzt:** In den nächsten Stunden ist „jetzt“ der erste Balken der Reihe, im selben Maßstab wie die anderen. Er leuchtet wie eine Laterne: hellste Farbe und zwei Spalten breiter, aber ohne Schein drumherum, das wirkte unruhig. Regen und Schnee zeigt er wie alle. Ein Wettersymbol gibt es dort nicht mehr, das Wetter zeigt das Bild. In der Leiste von 0 bis 23 Uhr wandert das Symbol weiter mit der Zeit.
- **Stehengeblieben:** Wird das Widget lange nicht neu gezeichnet, etwa weil das Handy die App schlafen legt, wird aus „jetzt“ von selbst die Stunde des Bildes, zum Beispiel „12 Uhr“ (`WidgetDocument`, 1,4 Stunden nach Beginn der Stunde).
- **Luft:** Die Reihe der nächsten Stunden steht waagerecht genau in der Mitte. Steht unter den Uhrzeiten nichts, bleiben dort 12 bis 18 Zeilen frei, etwa so viel wie an den Seiten; in flachen Widgets mindestens 5.
- **Größen:** Ort, Wetterzeile, Höchst- und Tiefstwert, gefühlte Temperatur, Hinweise und die Temperaturen an den Balken haben je fünf Stufen, XS bis XL. Bei „Alle Zahlen“ begrenzt der Platz die Größe, damit keine Stunde verloren geht.
- **Balkengröße:** Klein (5 bis 28 Szenenpixel hoch, 6/10 des Stundenabstands breit), Mittel (13 bis 36, 7/10), Groß (16 bis 46, 8/10). Zwischen zwei Balken bleibt immer dunkler Grund.
- **Höhen** (`Rows`): Balkenfuß 266, halbe Sonnen 3 Zeilen darunter, Uhrzeiten 17 Zeilen unter dem Fuß, ohne Sonnen 11,5. Alles in der Leiste richtet sich danach, auch die Zonen zum Antippen (`Areas`).
- **Wenig Platz:** In kleinen und quadratischen Widgets rückt die Leiste zuerst bis zu 6 Zeilen die Wiese hinauf, dann schrumpfen große Balken, zuletzt der Abstand zum Regen. Für lesbaren Regen darf sie bis zu 12 Zeilen hinauf, wenn keine Zeichen auf der Wiese stehen. Dem Himmel nimmt sie dabei höchstens 29 Zeilen, nur die sehr flachen mehr; die Sonne bleibt ganz im Bild.
- Stehen Wetterzeichen auf der Wiese, rückt die Leiste nach unten oder die Balken werden niedriger, damit die Zeichen nicht im See stehen. Blumen wachsen nur über allem Geschriebenen.

## Zeichen für Regen, Schnee, Wind und Gewitter

- Sie gelten für den Rest des Tages, mindestens für die nächsten zwölf Stunden, und erscheinen nur, wenn etwas ansteht: Regen und Schnee ab 0,15 L oder cm, Böen ab 40 km/h, Gewitter. Wahlweise UV-Index ab 6 und die nächste Sonnenzeit.
- Läuft es schon, steht dort „bis“ und der Rest der Menge, sonst „ab“. Eine trockene Stunde beendet den Regen nicht. Gezählt wird höchstens so weit, wie die 20-Stunden-Leiste reicht; dauert es länger, steht die Menge ohne Uhrzeit da. „Bis 5 Uhr“ meint also immer das nächste Mal 5 Uhr.
- **Stunden:** Open-Meteo nennt Regen, Schnee, Gewitter, Böen und UV für die Stunde davor, Temperatur, Wolken und Nebel für den Augenblick. Beim Einlesen wird das auf die beginnende Stunde umgerechnet. Als Schnee zählt, was überwiegend als Schnee gemessen ist, auch wenn der Wettercode Regen sagt.
- **Auto** sucht den Platz: ganz neben dem Ort, in hohen Widgets darunter, gekürzt neben dem Ort, sonst über der Leiste. Fest wählbar sind Mitte, Links und Unten. Der Platz hängt nur von Form und Größe ab, nie von der Uhrzeit: Sonne und Mond weichen aus, notfalls bleiben sie den Tag über zwischen Berg und Schrift. Lange Wetterzeilen wie „Sonnenuntergang 20:12“ werden dafür etwas kleiner.
- **Regen und Schnee unter den Stunden:** Ein Streifen reicht von der ersten bis zur letzten nassen Stunde, eine einzelne trockene beendet ihn nicht. Regnet es schon, beginnt er bei „jetzt“ mit dem Rest der laufenden Stunde. Die Menge steht immer mittig unter ihrem eigenen Streifen, nie neben oder unter einem fremden. Stünde sie am Rand nicht mittig, rücken die Balken etwas zusammen; kommen sich Mengen in die Quere, werden sie kleiner statt wegzufallen.
- **Abstand zum Regen:** von der Uhrzeit bis zum Streifen 6,5 (eng), 11 (normal) oder 16 Zeilen (weit).
- **Mengen:** fünf Größen um 9 Szenenpixel (Vorgabe L, etwa 11), der Tropfen wächst mit. Farbe: leuchtend, ruhig wie die Uhrzeiten oder reines Weiß, die einzige fünfte Farbe im Bild (`Levels.WHITE`).
- **Vier Arten** (`RainInfo`): aus, Linie, Streifen, Grafik. Dazu normal oder zart (`RainTone`): zart hängt der Regen wie ein Schleier und tritt hinter die Stunden zurück.
- **Grafik:** Vom Streifen hängt der Regen herunter, je länger, desto stärker; ab 1 L je Stunde hat er die volle Länge. Sie misst 26 Zeilen in hohen Widgets, 13 in quadratischen und mindestens 6; bei zwölf Stunden steht an jedem Balken die Zahl. An trockenen Tagen gehört der Platz dem Himmel.
- Halbe Sonnen für Auf- und Untergang gibt es auf Wunsch in jeder Leiste.

## Schrift und Himmel

- Das Bild richtet sich nach der Schrift (`Quiet`): Der tiefe Himmel reicht so weit hinunter wie der linke Textblock, Wolken bleiben daneben, Sonne und Mond steigen rechts davon auf und sind mittags wieder auf ihrer gewohnten Bahn. Bleibt oben kein Platz, ziehen sie flacher neben dem Berg vorbei.
- Ein Textblock hat immer eine Farbe (`Writing`). Dunkel wird er nur, wenn der größte Teil dahinter wirklich hell ist (Ton 2 oder 3). Auf einem mittleren Ton bliebe sonst ein heller Fleck um die Schrift. Ränder und Schatten gibt es nicht.
- Steht doch einmal eine Scheibe dahinter, etwa in sehr kleinen Widgets, kehren sich die Buchstaben genau an ihrer Kante um.

## Einstellungen zum Antippen

- Oben steht das echte Widget in Bewegung und in seiner Form (`Stage`). Jeder Teil hat einen Rahmen mit Namen (`Areas`): Ort und Texte, Temperatur, Hinweise, Landschaft, Stundenleiste, Regen. Antippen holt den Teil näher heran, darunter stehen nur seine Schalter (`Panels`).
- Das Bild steht beim Blättern still. Es bewegt sich nur, wenn ein anderer Teil gewählt wird.
- Die Leiste ganz unten führt immer zu allen Teilen, auch zu ausgeschalteten. Die sind dort blasser.
- Drei Knöpfe betreffen das ganze Widget: Vorlagen, Wetter ausprobieren, weitere Einstellungen.
- Jede Änderung gilt sofort und lässt sich mit „Rückgängig“ zurücknehmen. Jeder Bereich hat dazu „Diesen Bereich zurücksetzen“, sobald er vom Auslieferungszustand abweicht. Deshalb gibt es keine Rückfragen, mit einer Ausnahme: das Aussehen auf alle Widgets übertragen.
- Was man wählt, sieht man vorher: Leisten, Größen, Farben und Wetter sind kleine Ausschnitte des eigenen Widgets (`samples`), schnell gezeichnet ohne Bewegung (`Stills`).
- **Wetter ausprobieren** zeigt das Widget zu jeder Uhrzeit und bei jedem Wetter und spielt einen ganzen Tag ab. Das Widget auf dem Startbildschirm ändert sich dabei nicht.
- **Begegnungen** (`Encounters`): Wer ein Tier oder ein Detail einschaltet, sieht es kurz oben im Bild, in einem Moment, in dem es wirklich vorkommt. Die Regeln vom See werden dafür nicht umgangen.
- **Rundgang** (`Outing`, `Tour`): zehn Szenen durch das Jahr, je 5 Sekunden, in denen mehrere Dinge zusammenkommen. Er beginnt von selbst, wenn man „Tiere und mehr“ zum ersten Mal öffnet; Tippen führt weiter. Zu sehen ist nur der See, der Name der Szene und was es dort gibt, ohne Stunden und Hinweise. Ausgeschaltetes fehlt.
- „Fertig“ schließt erst den offenen Bereich, auf der Hauptseite dann die App.
- Steht nichts an, zeigen Hinweise, Regen und Vorlagen ein Beispiel und sagen das auch.
- Die App trägt die vier Farben, die der See gerade hat (`Dress`). Zu helle Flächen werden abgedunkelt, damit alles lesbar bleibt.
- **Einrichtung** (`Wizard`): Ort, Standort immer erlauben, wie viel zu sehen sein soll. Jede Antwort gilt sofort; wer zwischendurch geht, kommt beim nächsten Öffnen zur offenen Frage zurück. Ohne Standort als Dauererlaubnis entfällt der zweite Schritt.
- Große Schrift: Auswahlen stehen untereinander statt nebeneinander. Querformat: Bild links, Schalter rechts.

## Sprachen

- Alle Wörter stehen in `strings.xml`, eine Datei je Sprache; Englisch ist die Vorgabe. `scene` und `weather` kennen nur `Word`, die App setzt die Übersetzung ein (`Tongue`, `Say.kt`). Ohne App, also in Tests und im Vorschauprogramm, sprechen sie Deutsch.
- Datum, Wochentage, Komma, Wochenbeginn und Uhr kommen vom Handy, Ziffern sind immer 0 bis 9.
- **Wählbar** unter „Weitere Einstellungen“: Sprache (wie das Handy, Deutsch, Englisch), Regen in Litern, Millimetern oder Zoll, Schnee in Zentimetern oder Zoll, Wind in km/h, m/s oder mph (dann auch die Sicht in Meilen). Die Sprache merkt sich Android selbst (`LocaleManager`), die Einheiten gelten für alle Widgets.
- Ohne eigene Wahl folgen die Einheiten dem Land des Handys und dessen Einstellung für Maße. Auf Deutsch sind es immer Liter, Zentimeter und km/h.
- „22 Uhr“ gibt es nur auf Deutsch. In anderen Sprachen wird daraus eine andere Schreibweise, gespeichert bleibt die eigene Wahl.
