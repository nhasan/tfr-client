# tfr-client

[![Tests](https://github.com/nhasan/tfr-client/actions/workflows/test.yml/badge.svg)](https://github.com/nhasan/tfr-client/actions/workflows/test.yml)

The Kotlin loader refreshes FAA temporary flight restrictions for FlightIntel.
It replaces the retired Perl job. It publishes two compatible outputs.

- FlightIntel-api serves the Postgres rows as JSON at `GET /tfrs`.
  The Android app requests `GET /tfrs?include=schedules` and can also
  read the original response.
- Older apps still download `tfr_list.xml`. Keep its format, first-window
  times, public path and accompanying `tfr_control.txt` file unchanged.

## How it works

Every 5 minutes it:

1. reads the FAA's list, `GET https://tfr.faa.gov/tfrapi/getTfrList`;
2. reads each TFR's detail, `GET https://tfr.faa.gov/download/detail_<id>.xml`
   (AIXM 4.5), once each, as `load_tfr.pl` did: a TFR whose detail can't be
   read or parsed is left out and counted as failed;
3. writes `tfr_list.xml` and `tfr_control.txt`, through a temporary file so
   neither is seen half written;
4. replaces the `tfrs` table's rows with the TFRs read, in one transaction, so
   the API never sees some old and some new, and records the load in
   `tfr_sync_state`.

If no TFR at all can be read, nothing is written: that's more likely the FAA's
trouble than no TFRs, so the last list stays.

## Settings

Environment variables, so the same image runs anywhere:

| Variable | Default | |
|---|---|---|
| `TFR_OUTPUT_DIR` | `/app/data` | where `tfr_list.xml` goes: SWAG's `www/data`, mounted |
| `TFR_POLL_MINUTES` | 5 | how often to load, at least 1 |
| `TFR_FAA_URL` | `https://tfr.faa.gov` | the FAA's TFR site |
| `DB_URL` | `jdbc:postgresql://postgres:5432/postgres` | |
| `DB_USER` | `postgres` | |
| `DB_PASSWORD` | | without it, only the file is written |
| `TFR_LOG_LEVEL` | `INFO` | `DEBUG` logs each detail read |
| `TFR_LOG_DIR` | | log files there as well as the console, rolled daily |
| `TFR_LOG_KEEP_DAYS` | 14 | |

`--once` loads once and exits, failing if no TFR could be read.

## The `tfrs` table

A row a TFR: `notam_id` (such as `6/2992`), `type`, `name`, `city`, `state`,
`facility`, `active`, `expires`, `seq` (its place in the FAA's list), `loaded`,
and `data`, the whole TFR as JSON:

```json
{
  "notamId": "6/2992",
  "name": "261216-27010 Palm Beach VIP",
  "type": "VIP",
  "city": "West Palm Beach",
  "state": "Florida",
  "facility": "ZMA",
  "active": "2026-12-17T04:00:00Z",
  "expires": "2027-01-04T04:59:00Z",
  "minAltitude": { "feet": 0, "reference": "AGL" },
  "maxAltitude": { "feet": 17999, "reference": "MSL" },
  "reason": "Temporary flight restrictions for VIP Movement",
  "instructions": ["A. ...", "B. ..."],
  "text": "!FDC 6/2992 ZMA FL..AIRSPACE WEST PALM BEACH, FLORIDA..",
  "shapes": [{ "maxAltitude": { "feet": 17999, "reference": "MSL" }, "points": [[27.15317, -80.2408], "..."] }],
  "areas": [{
    "name": "Area A",
    "parts": [{
      "op": "BASE",
      "vertices": [{
        "kind": "CIRCLE", "lat": 26.67972, "lon": -80.0575, "radiusNm": 30,
        "navaid": "Palm Beach", "navaidType": "VORTAC", "ident": "PBI", "bearing": 94, "distanceNm": 1.6
      }]
    }]
  }]
}
```

Absent fields are left out. A part's `op` is `BASE`, `UNION` (added) or `SUBTR`
(taken away); a vertex's `kind` is `POINT`, `CIRCLE` or `ARC`, with an arc's
`direction`, `CW` or `CCW`. Areas and shapes carry their own altitudes and
times, and `dailyStart` and `dailyEnd` when they're in effect only some hours
of each day.

## Area schedules

The existing `data` JSON retains the first window for each area and shape.
The loader adds a nullable `schedules` JSONB column with an idempotent schema
upgrade and writes it in the same transaction as `data`. The original API
continues to select only `data`. Only requests with `include=schedules`
receive any extra fields. Both services can be upgraded independently.
An older loader can still replace the rows, leaving `schedules` null.

Each entry records an FAA area group's `scheduled` flag, `dayCodes` and
all its `windows`. A window's own day codes take precedence. Times are UTC.
The optional `areaIndex` and list of `shapeIndices` refer to the original
zero-based arrays in `data`. A group can span multiple outlines or have no
geometry. Preserve its timing in both cases. Keep this extension out of
the legacy XML.

## Build and deploy

```sh
./gradlew test installDist
docker build -t pr0t0n/tfr-client-flightintel .
```

On the server it runs as the `tfr` service of FlightIntel's Docker Compose
stack, which [nms-client's deploy scripts](https://github.com/nhasan/nms-client/tree/main/deploy)
build, publish and deploy.

## Checked against load_tfr.pl

It's a port of `load_tfr.pl`'s parser, its state kept and handled in the same
order. On the 58 TFRs the FAA listed on 14 December 2026, both wrote the same
`tfr_list.xml`, 365,451 bytes, but for its timestamp. `LoaderTest` checks five
of them, which between them have circles, arcs, points, areas taken away,
daily times, replaced TFRs, restrictions and each type, against what
`load_tfr.pl` wrote for them, byte for byte. `NamesTest` checks names
capitalized as Text::Autoformat's highlight case did, 119 of them.

## License

GNU General Public License v3.0; see [LICENSE](LICENSE).
