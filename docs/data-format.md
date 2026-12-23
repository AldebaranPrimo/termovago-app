# Format of a recording

One CSV file per recording, `YYYY-MM-DD_hh-mm-ss.csv` (start time). UTF-8, comma-separated columns, decimal point, first line with the
names. One line every 2 seconds, plus one at every change of temperature or humidity (up to version 0.2.1, one for every signal received,
with bursts of identical lines). An empty column means "not available at that moment".

The names of the files and columns are in Italian because recordings and exports already made use them: changing them would make those
unreadable.

If the recording has a title, it is in a text file next to it with the same name, `YYYY-MM-DD_hh-mm-ss.txt`: only the title, in UTF-8.
Without a title there is no file.

| Column | Meaning |
|---|---|
| `ora` | local date and time with offset, to the millisecond: `2026-12-15T13:05:09.250+01:00` |
| `termometro` | Bluetooth address of the thermometer |
| `temperatura_c` | degrees Celsius, one decimal |
| `umidita_pct` | relative humidity, percentage |
| `batteria_pct` | battery of the thermometer; empty until it has broadcast it |
| `segnale_dbm` | strength of the Bluetooth signal: the closer to zero, the stronger |
| `lat`, `lon` | decimal degrees, WGS84 |
| `quota_m` | metres above the WGS84 ellipsoid, not above sea level: in Italy about 40-50 m more |
| `precisione_m` | radius within which the position is right 68% of the time, according to Android |
| `velocita_ms` | metres per second |
| `eta_posizione_s` | how many seconds old the position was when the temperature arrived |

The position columns stay empty until GPS has a fix. If it then loses the signal, the last known position stays: `eta_posizione_s` keeps
growing. Whoever reads the file must therefore discard old positions: the map in the app uses only those within 10 seconds and with
`precisione_m` within 50.

The feels-like temperature is in no file: it is recalculated from temperature and humidity (`FeelsLike.java`).

## Notes

The notes on how it felt are in another file, `YYYY-MM-DD_hh-mm-ss_note.txt`, which exists only if there is at least one. UTF-8, one line
per note, four tab-separated columns and no header: time (as in the CSV), latitude, longitude, text. Time and position are those of the tap
on "Note how it feels"; latitude and longitude are empty if the position was not reliable at that moment.

## Weather

The local weather at the start and at the end is in `YYYY-MM-DD_hh-mm-ss_meteo.txt`, from version 0.11.0. UTF-8, tab-separated columns, a
header line and at most two lines: `inizio` (start, at the first position accurate to 50 metres) and `fine` (end, at "Stop", with the last
known position). Without any position there is no file. The values come from [Open-Meteo](https://open-meteo.com)
([documentation](https://open-meteo.com/en/docs)), for the quarter of an hour that contains the moment, written as the service gives them.
If there was no connection they stay empty, and the app asks for them again when the list of recordings is opened, up to 90 days later.

| Column | Meaning |
|---|---|
| `momento` | `inizio` or `fine` |
| `ora` | when it was taken, as in the CSV |
| `lat`, `lon` | position rounded to two decimals, about one kilometre: the one sent to the service |
| `ora_dato` | start of the quarter of an hour of the values, in seconds since 1 January 1970 UTC; empty if not downloaded yet |
| `quota_m` | height of the point above sea level, according to the service |
| `temperatura_c`, `percepita_c` | air temperature at 2 metres and feels-like temperature, °C |
| `umidita_pct`, `nuvole_pct` | relative humidity and cloud cover, percentage |
| `codice_wmo` | current weather, WMO code (table at the end of the Open-Meteo documentation) |
| `pioggia_mm` | precipitation in the previous quarter of an hour |
| `vento_kmh`, `raffiche_kmh` | wind at 10 metres and gusts |
| `sole_wm2`, `sole_diretto_wm2` | total and direct solar radiation, average of the previous quarter of an hour |
| `giorno` | 1 by day, 0 by night |

## Links

If a link was created for a recording, `YYYY-MM-DD_hh-mm-ss_link.txt` keeps its key, its expiry (seconds since 1 January 1970 UTC) and,
from version 0.14.0, the code to delete it, tab-separated. It is neither exported nor shared.

The server receives a JSON text, compressed with gzip, with four strings: `titolo` (title), and `letture` (readings), `note` and `meteo` in
the formats above but without anything that would tell where the trip started or ended: the columns removed stay empty.

## Export of all recordings

"Export all" writes a zip file, `termovago-YYYY-MM-DD_hh-mm.zip`, with:

- `registrazioni/`: the files described above, exactly as they are;
- `indice.properties`: `formato=1`; for each file a line `registrazioni/<name>=<CRC-32 in hexadecimal>`; the chosen thermometer, in
  `impostazione.indirizzo` and `impostazione.modello`.

The import refuses the file if the index is missing, if the format is not 1, or if even a single file is missing, extra or has a different
checksum.
