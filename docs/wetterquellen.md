# Wetterquellen

Alle Dienste werden über Open-Meteo abgefragt, ohne Konto und Schlüssel und immer mit einer einzigen Anfrage (`models=`).

| Auswahl | Modell bei Open-Meteo |
|---|---|
| Automatisch (Standard) | `best_match`, in Deutschland fast immer der DWD |
| Deutscher Wetterdienst | `icon_seamless` |
| Europäisches Wetterzentrum | `ecmwf_ifs` |
| Britischer Wetterdienst | `ukmo_seamless` |
| Alle drei zusammen | die drei darüber |

- `best_match` wird bei jeder festen Auswahl mitgefragt und füllt nur Lücken: Sichtweite, UV-Index, Schneehöhe liefert nicht jeder Dienst.
- **Zusammen:** Temperatur, gefühlte Temperatur, Wind und Böen sind der Mittelwert. Beim Regen zählt für jede Stunde der Dienst mit der mittleren Menge; von ihm kommen auch Wettercode, Schnee und Bewölkung. Sieht nur einer Regen, bleibt es trocken. Ein Mittelwert der Mengen würde zu oft Nieselregen zeigen, und Wettercodes lassen sich nicht mitteln.

## Vergleich mit Messungen

Vorhersagen vom Vortag gegen stündliche Messwerte von 14 DWD-Stationen (Bright Sky), 60 Tage bis 23.12.2026, 20.050 Stunden. Regen ab 0,1 mm.

| | Temperaturfehler | mehr als 3 °C daneben | Regen erkannt | falscher Alarm | Fehler der Regenmenge |
|---|---|---|---|---|---|
| Automatisch | 0,95 °C | 3,2 % | 74 % | 45 % | 0,087 mm |
| DWD | 0,94 °C | 3,0 % | 69 % | 42 % | 0,088 mm |
| ECMWF (0,25°) | 1,08 °C | 3,6 % | 76 % | 43 % | 0,086 mm |
| Met Office | 1,20 °C | 7,9 % | 71 % | 46 % | 0,093 mm |
| NOAA (GFS) | 1,44 °C | 11,6 % | 72 % | 47 % | 0,097 mm |
| Météo-France | 1,23 °C | 7,6 % | 68 % | 42 % | 0,090 mm |
| **DWD, ECMWF, Met Office zusammen** | **0,90 °C** | **2,6 %** | **75 %** | **38 %** | **0,074 mm** |

- Zusammen war die Temperatur an 11 von 14 Orten am besten, in Stuttgart und Kempten lag der DWD allein vorn, in Freiburg gleichauf.
- `ecmwf_ifs` (9 km) lag an vier geprüften Orten bei der Temperatur gleichauf mit der groben Fassung (0,87/1,25/0,89/1,12 gegen 0,89/1,27/0,91/1,10 °C) und liefert zusätzlich die Sichtweite.
- Ein Herbst und Winter in Deutschland, mehr sagt der Vergleich nicht. Gewitter im Sommer sind nicht dabei.
- Übertragen werden 3 KB für einen Dienst, 6 KB für alle drei.
