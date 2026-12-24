# Architecture

MyWeather follows a pragmatic, layered, unidirectional-data-flow design.

```
Compose UI  ──actions──>  ViewModel  ──suspend calls──>  Repository (interface)
     ^                        |                                   |
     ├────── StateFlow ───────┤                                   v
     └── one-off events ──────┘                      WeatherRepositoryImpl
         (toasts, haptics)                           ├─ NwsApi  (Retrofit + OkHttp)
                                                     ├─ Room    (SQLite cache)
                                                     └─ mappers (DTO → domain)
```

## Layers

### `core`: pure Kotlin

Nothing here needs a device, so it is all unit-tested.

- **`GeoPoint`**: a validated lat/lon. Rounds to 4 decimal places for cache keys
  (NWS itself rounds to 4 dp, ~11 m), always formats with dot decimals, and parses
  what people paste: `36.85, -76.28`, `(36.85, -76.28)` or `36.85° N, 76.28° W`.
- **`GridPoint`** and **`GridMath`**: an NWS grid cell and the ring around it.
- **`TimeSource`**: a one-method clock seam, so freshness is testable.
- **`Uuid7Generator`**: RFC 9562 version 7 ids. Ids made in the same millisecond
  keep increasing, and a clock that steps back never produces a smaller id.
- **`UtcTimestamp`** and **`WeatherTimeFormatter`**: storage and export use UTC
  ISO-8601 with a trailing `Z`. The screen uses "4 min ago", "Expires in 2h 15m"
  and "Today 2:00 PM – 6:00 PM" in the *location's* time zone. After a week an age
  becomes a date.
- **`WeatherConditions`**: turns NWS wording into one of ten conditions. The icon
  path is only consulted when the words say nothing.
- **`UnitFormatter`**: the only place that converts or rounds for display.
- **`ChartGeometry`**: maps temperatures to points and touches back to hours. The
  curve never overshoots a high or a low.
- **`Telemetry`**: the last 200 diagnostic events, in memory only. Coordinates are
  shortened before they are recorded.

### `domain`: models and contracts

`WeatherRepository` returns `Success | NoCoverage | Unavailable`, so the UI can
react to every outcome. `AreaWeather` carries two honest facts alongside the data:

- **`Freshness`**: where the forecast came from (`Network`, `Cache`, `Stale`) and
  when it was really retrieved.
- **`AlertCheck`**: `NotChecked`, `Checked(freshness)` or `Failed`, so "no alerts"
  and "couldn't check" are never confused.

`AreaWeather.reading(now)` decides what "now" means: a measured temperature under
90 minutes old, else this hour's forecast, else the current period. Periods that
have already ended are skipped, and the current one is not repeated under
"Coming up".

`WeatherAlert.description` and `instruction` are passed through untouched from the
network to the screen, the clipboard and the share sheet.

### `data`: the real work

- **`data.remote`**: `NwsApi` returns Retrofit `Response<T>` so the repository can
  read headers and handle `304`. `HttpCacheInterceptor` is outermost, then
  `NwsHeaderInterceptor` sets the User-Agent and `Accept`. See
  [CACHING.md](CACHING.md). `UserAgentRules` rejects text that would break an HTTP
  header.
- **`data.local`**: Room, database version 3. See *Database* below.
- **`WeatherRepositoryImpl`**: resolves metadata, fetches the primary forecast,
  fills in the neighbors with at most four requests at a time, and gathers alerts,
  hourly data and an observation at the same time. If the nearest station has no
  temperature it tries the next two.
- **`data.location`**: `raceProviders` asks every enabled provider at once and
  takes the first real answer within 10 seconds, then falls back to a last-known
  fix under 10 minutes old. `LocationResult` has a type for each way it can end.
  Only coarse permission is ever requested.
- **`data.backup`**: `SavedLocationBackupCodec` is the file format,
  `SavedLocationBackupService` joins it to the repository, and `BackupFileGateway`
  is the only part that touches Android files. Import only appends: a location
  whose id is already present is left exactly as it is.
- **`data.settings`**: DataStore behind the `SettingsRepository` interface.

### `di`: manual injection

`AppContainer` builds the object graph once, owns an application
`CoroutineScope`, keeps the live User-Agent in sync with the saved setting, and
exposes a single `ViewModelProvider.Factory`. The database is built first so its
`http_cache` DAO can be handed to the OkHttp client.

### `ui`: Compose

A `Scaffold` with a bottom bar hosts a `NavHost` with three destinations over one
shared sky.

- **Dashboard**: a `HorizontalPager` of the current place and the saved ones.
  `DashboardViewModel` keeps one `PageContent` per place and cancels an older load
  when a newer one starts, so a slow answer can't replace a newer one. Toasts,
  haptics and sounds travel as events through a channel, so one raised before the
  screen is listening still arrives.
- **Sky**: `WeatherAtmosphere` draws a mesh gradient in Display P3 and
  `AmbientSky` draws sun, moon, stars, clouds, rain, snow, fog and lightning on a
  `Canvas`. It is capped at about 30 frames a second, runs only while the
  dashboard is resumed, and holds still when motion is reduced.
- **Header**: the list blurs progressively as it scrolls under the header, using
  `Modifier.blur` with a gradient radius.
- **Glyphs, chart and gauges** are `Canvas` drawings. Icons are hand-built
  `ImageVector`s. There are no image assets.
- **Feedback**: `AndroidHaptics` composes vibration primitives and falls back to a
  predefined effect when a phone lacks them. `ToneSynthesizer` renders short WAV
  cues in Kotlin, and `WeatherFeedbackPlayer` plays them through `SoundPool`. Sound
  is off by default. Ordinary buttons don't play a cue because Compose already
  makes the system click.
- **Motion** is reduced when the app setting is on or when Android's animator
  duration scale is zero.

## Database

| Version | Change |
| --- | --- |
| 1 | `point_metadata`, `forecast_cache`, `saved_location` |
| 2 | Added `http_cache` |
| 3 | `saved_location.uid` (UUIDv7, unique) and `point_metadata.sourcesJson` |

`Migrations` upgrades 1 → 2 → 3 in place. **Saved locations are kept** and each
gets an id built from its original creation time. Cached weather is cleared once,
because it can be downloaded again. Going back to an older version of the app
rebuilds the database from scratch.

KSP exports each version to `app/schemas`. Those files are build output that
happens to be committed, so let the build write them.

## Why these choices

- **Manual DI over Hilt**: fewer moving parts, less generated code to trust, a
  smaller APK, and nothing extra to keep version-aligned.
- **Interface seams** (`WeatherRepository`, `SettingsRepository`,
  `LocationSource`): ViewModels and the repository are tested with simple fakes
  and no Android runtime.
- **Single module**: the codebase is small, and package structure is enough.
- **KSP only for Room**: nothing else needs an annotation processor.
