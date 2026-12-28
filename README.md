<p align="center"><img src="docs/immagini/icona.svg" width="112" alt="Termovago icon: a thermometer bent like a road, from blue to red"></p>

<h1 align="center">Termovago</h1>

<p align="center"><b>English</b> · <a href="README.it.md">Italiano</a> · <a href="https://termovago.tomita.it/en">Website</a></p>

<p align="center">Your route, coloured by temperature.</p>

Termovago is an Android app that reads a Bluetooth thermometer while you walk or cycle, and draws your route from blue to red on a
topographic map. It is completely useless, but good fun.

It speaks English and Italian, following the phone's language. It is not publicly on Google Play yet: for now you
[build and install it](#building-and-installing) from a PC.

| On the way | Back home | Noting how it feels |
|---|---|---|
| <img src="docs/immagini/en/in-cammino.webp" width="240" alt="The screen while recording: 3.7 degrees, the chart of the last 30 minutes, the small map, humidity and feels-like temperature"> | <img src="docs/immagini/en/mappa.webp" width="240" alt="The map of a walk: the route is blue on the shaded side and yellow in the sun; a purple circle marks where it felt colder"> | <img src="docs/immagini/en/sensazione.webp" width="240" alt="The panel with four ready-made buttons and a field for your own words"> |

The screenshots show a made-up trip.

## Why the name

*Termo* comes from the Italian *termometro*, thermometer. A *girovago* is a wanderer, someone who roams about with no particular
destination. Termovago is a thermometer that does just that.

## What it does

- **Records** temperature and humidity every 2 seconds together with your position, even with the screen off and the phone in your pocket.
  You can read the temperature in the notification and in the home-screen widget.
- **On your wrist**: with a Wear OS watch, a tile and the watch face show the temperature while the phone records. This part is new and has
  not been tried on a real watch yet.
- **Shows** the temperature, what it feels like, the chart of the last 30 minutes and a small map of where you are.
- **Notes how it feels**: one tap where it feels colder, or the wind picks up. Later you compare it with what the thermometer measured.
- **Works offline**: before setting out you download the map of the area.
- **Back home**, a map of the route in colour, with the coldest and warmest points marked, and a chart of temperature, feels-like
  temperature and humidity. Next to them is the local weather at the start and at the end.
- **Shares a trip with a link**: a web page with map and chart that needs nothing installed. It lasts 30 days, you can delete it sooner, and
  the 200 metres around the first and the last reliable GPS position are never sent.
- **Exports** all the recordings to a single file, and imports them again. Each recording is a CSV that opens in a spreadsheet
  ([format](docs/data-format.md)).

## Which thermometers

The app reads the **SwitchBot** Meter, Meter Plus, Outdoor Meter, Meter Pro and Meter Pro CO2. Only the Outdoor Meter has been tried; the
others use the same published format. There is nothing to pair: the app listens to what the thermometer broadcasts.

A thermometer from another brand might work too, if it broadcasts its data in the same format. None is known so far. To add a different
format, start from `Reading.java` and from the Bluetooth filter in `RecordingService.java`.

## Good to know

- You need a phone with **Android 13** or later and a 64-bit ARM processor.
- The thermometer is slow: it takes tens of seconds to follow the air, and a quarter of an hour or more after leaving a heated house. Those first minutes
  are shown in grey.
- The feels-like temperature does not take the wind into account.
- Turn battery saver off before you set out, or the phone may stop GPS when the screen is off. The app warns you.

## Your data

No account, no ads, no analytics. The recordings stay on your phone, and leave it only when you share them, export them or create a link.
[OpenTopoMap](https://opentopomap.org) sees which parts of the map you look at, [OpenFreeMap](https://openfreemap.org) which areas you
download, and [Open-Meteo](https://open-meteo.com) receives your area, rounded to about one kilometre, at the start and at the end of each
recording. Links are kept by the server in `pagina/server/`, on Cloudflare: anyone who has the link can see the trip. A paired Wear OS watch
receives the temperature, the feels-like temperature and the humidity, never your location, through Google Play services: over Bluetooth
or, when phone and watch are apart, through Google's servers.

## Building and installing

You need JDK 17 and the Android SDK with platform 37, pointed to by `JAVA_HOME` and `ANDROID_HOME`. From the `android/` folder (on Windows,
`.\gradlew.bat`):

```
./gradlew test assembleRelease
```

With USB or wireless debugging switched on on the phone (`adb` is in `platform-tools`, in the SDK folder):

```
adb install -r app/build/outputs/apk/release/app-release.apk
```

The watch app is built by the same `./gradlew test assembleRelease`. With wireless debugging switched on on the watch (Wear OS 4 or later), install it with
`adb -s <watch> install -r wear/build/outputs/apk/release/wear-release.apk`: it only talks to a phone app built on the same PC.

For development, `assembleDebug` builds "Termovago prova", a separate app with recordings of its own. The `play` build type is the one the
author uploads to Google Play: without its key file (`segreti/`, not in the repository) it cannot be signed. The release build is signed with
the debug key of the PC it is built on, so it cannot be updated from another PC without uninstalling it first, which **deletes the
recordings**: export them before.

If you publish your own build, point it to your own server: the address is `PAGE` in `android/app/build.gradle.kts`.

## The web page

`pagina/` holds the website, the page of a trip and the small server that keeps the links. It needs Node 24 or later:

```
npm ci
npm test
npm run dev
```

To try the links on your PC, run `npm run build` and `npx wrangler dev --port 8797`, then build the app with
`./gradlew assembleDebug -PtestPage=http://localhost:8797` and run `adb reverse tcp:8797 tcp:8797`. To publish your own page, fill in
`wrangler.jsonc`: the comment at the top says how.

## Translations

The app's texts are in `android/app/src/main/res/values/strings.xml` (British English, used for any language without a translation) and
`values-it/strings.xml` (Italian). To add a language, copy `values-it/strings.xml` to `values-<code>/strings.xml` (for example `values-fr`),
set its `language` text to the same code, and translate the rest keeping the placeholders such as `%1$s`. The texts of a trip's page are in
`pagina/src/texts.js`, those of the watch app in `android/wear/src/main/res/`. The tests check that nothing is
missing. Texts that sound natural are worth more than literal ones.

## Contributing

Bug reports and pull requests are welcome. Please run `./gradlew test` and, for the page, `npm test` before sending a change. The rules on
readings, colours and feels-like temperature are both in the app and in `pagina/src/`: change them together. Some names of files and columns
are in Italian on purpose, because recordings already made use them.

## How it is made

Java, one module for the phone and one for the watch, and [MapLibre](https://maplibre.org) for the map. The page is
plain JavaScript, with the same library.

| File in `android/app/src/main/java/it/marcopreti/termovago/` | What it does |
|---|---|
| `RecordingService` | listens to the thermometer and GPS and records, even with the screen closed |
| `MainActivity` | starts and stops, choice of thermometer, values, notes, small chart and map |
| `RecordingsActivity` | the list of recordings |
| `MapActivity`, `ChartActivity`, `TrackActivity` | map and chart in full screen, and what they have in common |
| `Archive`, `Transfer` | all the recordings in one file, and back |
| `Panel`, `RecordingPanel`, `NotePanel`, `DataPanel`, `LocationPanel` | the panels that slide up from the bottom |
| `Route`, `Basemap`, `SmallMap`, `MapWidth` | the coloured route, the map under it, and how much ground to show |
| `AreaActivity`, `OfflineMap`, `Tiles` | downloading the map of an area |
| `ChartView`, `TimeWindow`, `Quantity` | drawing the chart |
| `Track`, `Sampler`, `Reading`, `Recording`, `Note` | from the bytes received to the files, and back |
| `ColorScale`, `FeelsLike`, `BelowZero` | the colour of each temperature, what it feels like, the alert below zero |
| `SharedTrip`, `TripLink` | what is published of a trip, and its link |
| `Weather` | the weather at the start and at the end |
| `Language`, `Ui`, `State`, `WidgetTemperatura` | numbers and dates, shared screen parts, what the service shows, the widget |
| `Watch`, `WatchInstall` | sending the temperature to the watch, and offering to install the app there; the watch app is in `android/wear/` |

## Licence

The code is released under the [MIT licence](LICENSE). What it shows or includes keeps its own: maps © [OpenStreetMap
contributors](https://www.openstreetmap.org/copyright), SRTM, © [OpenTopoMap](https://opentopomap.org) (CC-BY-SA);
[OpenFreeMap](https://openfreemap.org) © [OpenMapTiles](https://www.openmaptiles.org/); weather data by
[Open-Meteo.com](https://open-meteo.com) (CC BY 4.0); Noto Sans font
([OFL](android/app/src/main/assets/fonts/OFL.txt)). Termovago is a personal project by Marco Preti, not affiliated with SwitchBot.
