# Aloft

A weather app for Europe that shows **your actual town**, the way the weather looks right now.

Open it in Salzburg on a rainy evening and you see the old town from the Mönchsberg, under a
grey sky, with rain streaking past and drops sliding down the glass. At night the windows light
up and the stars come out; in fog the hills fade away. One tap flies you over the place in 3D.

- **Living scene.** A free-licensed photo of your town (Wikidata → Wikimedia Commons, aerial
  view first) is regraded every frame by one AGSL shader. The sky is repainted for overcast,
  golden hour and night, and rain, glass drops, snow, fog, clouds and lightning are layered on
  top. A gentle gyroscope parallax makes it feel like a window.
- **Material 3 Expressive.** The sky picks the colour of the whole app (amber sun, blue rain,
  indigo night, violet storm), with big corners, shaped badges and solid tonal cards.
- **3D flyover.** Mapbox Standard with 3D buildings, terrain and open aerial photos, in a WebView.
  Light follows the sun at the place; rain, snow, fog and lightning follow the forecast, and a
  slider looks up to 24 hours ahead.
- **Forecast you can trust.** [Open-Meteo](https://open-meteo.com) picks the best regional model
  for every place (DWD ICON-D2, Météo-France AROME, KNMI and DMI HARMONIE, MeteoSwiss and more).
  Aloft also asks four independent models (ICON, AROME, ECMWF IFS, UK Met Office) and tells you
  how much they agree: “models agree ±0.4°” or “uncertain forecast ±2.8°”.
- **Rain in minutes.** 15-minute precipitation for the next three hours, and an optional
  heads-up about 45 minutes before rain starts.
- **Official warnings** from the national weather services through
  [MeteoAlarm](https://meteoalarm.org) (38 countries).
- **Widgets** in Pixel and HyperOS styles: a weather-tinted circle, a 4×2 scene with your
  town's photo and the next hours, and a minute-by-minute rain tile.

## Light on battery

- One **coarse** location fix (Wi-Fi/cell, balanced power) when the app is opened. No GPS
  tracking, no background location permission.
- Background refresh every 30 minutes through WorkManager, only with a network, batched with
  other jobs and respecting Doze. Widgets render from the cache.
- Refreshes are skipped while data is under 20 minutes old and you haven't moved 3 km.
- The scene renders only while visible: 60 fps when something falls, 30 fps otherwise.
- Places and photos are cached on disk, so each town is looked up once.

## Build

Requirements: JDK 17+, Android SDK 37. Android 13+ on the device (AGSL).

```
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The 3D flyover needs a free [Mapbox](https://account.mapbox.com/access-tokens/) **public**
token (`pk.…`). Paste it in the app's settings, or put `MAPBOX_TOKEN=pk.…` in
`local.properties` to bake it into your own build. Everything else works without any key.

## Data and credits

| What | Source | Licence |
|---|---|---|
| Forecast | Open-Meteo (national weather services' models) | CC BY 4.0 |
| Warnings | MeteoAlarm / EUMETNET | CC BY 4.0 |
| Place names | OpenStreetMap Nominatim | ODbL |
| Town photos | Wikidata + Wikimedia Commons, author shown in the app | per photo (CC BY / CC BY-SA / PD) |
| 3D view | Mapbox GL JS, Standard style | Mapbox terms |
| Aerial photos | basemap.at, swisstopo, IGN France, PDOK, PNOA Spain, GUGiK; Sentinel-2 cloudless by EOX elsewhere | open data, credited on the map |

Nominatim and Wikimedia are used within their usage policies: one lookup per place, cached,
with an identifying User-Agent.

## Privacy

Only coordinates leave the phone, and only to the services above. No analytics, no accounts.

## Install and update

Get the APK from [Releases](https://github.com/Vladislav290/aloft/releases/latest). The app finds new versions by itself and offers to update. To check by hand, long-press the icon and pick Updates. The hash and the signature of the file are checked before it is installed.

## Who made it

[Vladislav](https://github.com/Vladislav290): idea, design decisions, testing. The code and the texts were written together with Claude.

## License

Apache-2.0
