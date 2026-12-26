# Seewetter installieren

Diese Anleitung ist für das Handy. Für den PC geht es unten weiter: [Seewetter für Windows 11](#seewetter-für-windows-11).

**Du brauchst:** ein Handy mit Android 16 oder neuer. Nachsehen: Einstellungen > Telefoninfo > Softwareinformationen.

1. Die APK-Datei von der [neuesten Fassung](https://github.com/BloodBullet69/Seewetter/releases/latest) herunterladen und antippen.
2. Samsung sperrt fremde Apps zunächst. Kommt der Hinweis „Automatische Sperre“ (Auto Blocker): Einstellungen > Sicherheit und Datenschutz > Automatische Sperre kurz ausschalten.
3. Fragt das Handy, ob diese App Apps installieren darf: erlauben, dann zurück und **Installieren**.
4. Danach die Automatische Sperre wieder einschalten.
5. **Seewetter** öffnen, **Auf den Startbildschirm legen** antippen und bestätigen.
6. Die App fragt drei Dinge: den Ort, ob er mitwandern soll und wie viel zu sehen sein soll. Fertig.

**Neue Fassung:** Die neue Datei einfach antippen und **Aktualisieren** wählen. Widget und Einstellungen bleiben erhalten.

**Größe ändern:** Widget lange drücken, dann am Rand ziehen.

**Wetter:** Widget antippen. Auf einen Tag oder eine Stunde tippen, dann zeigt der See ihr Wetter. Nach oben schieben für die zweite Woche und Einzelheiten.

**Einstellungen:** In der App auf **Einstellen** tippen, rechts unter dem See. Im Bild auf den Teil tippen, der anders werden soll. Jede Änderung lässt sich mit **Rückgängig** zurücknehmen.

**Sprache und Einheiten:** Unter **Einstellen** auf **Weitere Einstellungen**. Dort lassen sich die Sprache (neun zur Auswahl) und alle Einheiten einzeln wählen.

**Mehr oder weniger Tiere:** Unter **Einstellen** auf **Landschaft**, dann **Tiere und mehr**. Der Regler geht von 0 % (nie) bis 100 % (fast immer ist etwas zu sehen).

**Wetterdienst wechseln:** Unter **Einstellen** auf **Weitere Einstellungen**. Dort steht auch, wie oft das Wetter geholt wird.

**Bleibt das Widget einmal stehen:** Einstellungen > Akku > Grenzen der Hintergrundnutzung > Nie schlafende Apps > Seewetter hinzufügen.

**Standort:** Auf Wunsch folgt das Widget dem Handy. Damit das auch ohne Öffnen der App klappt, unter **Einstellen** unten auf **Ort** tippen, dann auf **Einstellung öffnen**, und auf der nächsten Seite „Immer zulassen“ wählen.

**Daten auf dem Handy:** Kein Konto, keine Werbung. An den Wetterdienst Open-Meteo gehen nur die ungefähre Lage und was du in die Ortssuche tippst. Folgt das Widget dem Handy, fragt es den Ortsdienst von Android nach dem Namen des Ortes.

## Seewetter für Windows 11

Derselbe See als lebendiger Hintergrund auf dem PC, hinter den Symbolen auf dem Desktop. Das ist eine frühe Fassung, bisher auf einem einzigen PC ausprobiert.

1. Auf dem PC die [Fassung für Windows](https://github.com/BloodBullet69/Seewetter/releases/tag/windows-v0.1) öffnen und unter **Assets** die Datei **Seewetter-windows-0.1.zip** herunterladen (nicht „Source code“).
2. Mit der rechten Maustaste auf die Datei klicken, **Alle extrahieren** wählen und einen Ordner nehmen, der bleiben kann. Die Dateien darin gehören zusammen. Ein Installationsprogramm gibt es nicht.
3. **seewetter.exe** starten. Vielleicht zeigt Windows nur *seewetter* an.
4. Wahrscheinlich meldet Windows jetzt „Der Computer wurde durch Windows geschützt“. Das Programm ist nicht signiert, deshalb kann Windows nicht sagen, von wem es stammt. Ob du ihm vertraust, entscheidest du. Wenn ja: **Weitere Informationen**, dann **Trotzdem ausführen**.
5. Die Einstellungen gehen auf. Den Namen deines Ortes eintippen (keine Postleitzahl) und in der Liste auswählen. Fertig.

**Windows sperrt das Programm ganz:** Dann ist wohl die „Intelligente App-Steuerung“ (Smart App Control) eingeschaltet. Bitte schalte diesen Schutz nicht nur für einen See ab.

**Einstellungen:** Auf das Symbol von Seewetter neben der Uhr klicken; vielleicht steckt es hinter dem kleinen Pfeil. Temperatur und Stunden lassen sich im kleinen Bild deines Desktops verschieben.

**Neue Fassung:** Mit der rechten Maustaste auf das Symbol klicken und **Beenden** wählen. Dann die neuen Dateien über die alten kopieren und **seewetter.exe** wieder starten. Die Einstellungen bleiben.

**Entfernen:** Zuerst in den Einstellungen **Mit Windows starten** ausschalten, dann über das Symbol **Beenden** und den Ordner löschen. Dein eigenes Hintergrundbild wird nie verändert und ist danach wieder zu sehen. Einstellungen und letzte Vorhersage bleiben in `%LOCALAPPDATA%\Seewetter`, bis du auch diesen Ordner löschst.

**Daten auf dem PC:** Kein Konto, keine Werbung. An Open-Meteo gehen die Lage des gewählten Ortes, auf etwa einen Kilometer gerundet, und was du in die Ortssuche tippst, zusammen mit der Sprache. Nach deinem Standort fragt das Programm nicht.

Mehr dazu, auf Englisch: [Seewetter for Windows](windows/README.md).
