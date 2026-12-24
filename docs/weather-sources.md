# Weather sources

All services are queried through Open-Meteo, without an account or key and always with a single request (`models=`).

| Choice | Model at Open-Meteo |
|---|---|
| Automatic (default) | `best_match`, in Germany almost always the DWD |
| German Weather Service | `icon_seamless` |
| European Centre (ECMWF) | `ecmwf_ifs` |
| UK Met Office | `ukmo_seamless` |
| All three together | the three above |

- `best_match` is queried along with every fixed choice and only fills gaps: not every service delivers visibility, UV index and snow depth.
- **Together:** temperature, feels-like temperature, wind and gusts are the mean. For rain, each hour counts the service with the middle amount; weather code, snow and cloud cover also come from it. If only one service sees rain, it stays dry. A mean of the amounts would show drizzle too often, and weather codes cannot be averaged.

## Comparison with measurements

Forecasts from the previous day against hourly measurements of 14 DWD stations (Bright Sky), 60 days up to December 23, 2026, 20,050 hours. Rain from 0.1 mm.

| | Temperature error | Off by more than 3 °C | Rain detected | False alarm | Error of rain amount |
|---|---|---|---|---|---|
| Automatic | 0.95 °C | 3.2 % | 74 % | 45 % | 0.087 mm |
| DWD | 0.94 °C | 3.0 % | 69 % | 42 % | 0.088 mm |
| ECMWF (0.25°) | 1.08 °C | 3.6 % | 76 % | 43 % | 0.086 mm |
| Met Office | 1.20 °C | 7.9 % | 71 % | 46 % | 0.093 mm |
| NOAA (GFS) | 1.44 °C | 11.6 % | 72 % | 47 % | 0.097 mm |
| Météo-France | 1.23 °C | 7.6 % | 68 % | 42 % | 0.090 mm |
| **DWD, ECMWF, Met Office together** | **0.90 °C** | **2.6 %** | **75 %** | **38 %** | **0.074 mm** |

- Together, the temperature was best at 11 of 14 places; in Stuttgart and Kempten the DWD alone was ahead, in Freiburg it was a tie.
- `ecmwf_ifs` (9 km) was level with the coarse version in temperature at four checked places (0.87/1.25/0.89/1.12 against 0.89/1.27/0.91/1.10 °C) and also delivers visibility.
- One autumn and winter in Germany; the comparison says no more than that. Summer thunderstorms are not in it.
- 3 KB are transferred for one service, 6 KB for all three.
