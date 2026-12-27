# `:app` module

The single application module for MyWeather. It contains everything: the Compose
UI, ViewModels, the domain contracts, and the data layer (NWS networking + Room
cache + framework location).

There is intentionally only one Gradle module. The project is small enough that
splitting it would add ceremony without benefit. Internal boundaries are enforced
by package structure and interface seams rather than by module boundaries.

## Layout

| Package | Responsibility |
| --- | --- |
| `core` | Pure Kotlin: `GeoPoint`, `GeoPolygon`, `LocalPlane`, `MapFrame`, `MapPack`, `GridPoint`, `GridMath`, `TimeSource`, `Uuid7Generator`, `UtcTimestamp`, `WeatherTimeFormatter`, `UnitFormatter`, `WeatherConditions`, `ChartGeometry`, `Comfort`. `Telemetry` is the one type here that also writes to Logcat. |
| `domain` | Domain models, `TilePosition`, and the `WeatherRepository` and `Basemap` contracts. |
| `data.remote` | Retrofit `NwsApi`, GeoJSON DTOs, `HttpCacheInterceptor`, `UserAgentProvider` + `UserAgentRules`, and `NetworkModule`. |
| `data.local` | Room entities, DAOs, `Migrations`, and `WeatherDatabase`. |
| `data.mapper` | Pure DTO → domain mapping. |
| `data.location` | `LocationSource` seam, `raceProviders`, and the framework-backed `LocationProvider`. |
| `data.map` | `BundledBasemap`: the offline map in `assets/basemap.mwmap`. |
| `data.backup` | `SavedLocationBackupCodec`, `SavedLocationBackupService`, and `BackupFileGateway`. |
| `data.cache` | `CacheManager`: how much is stored, and clearing it. |
| `data.network` | `ConnectivityObserver` for the status card. |
| `data.settings` | `SettingsRepository` seam and its DataStore implementation. |
| `data` | `WeatherRepositoryImpl` (cache-aside orchestrator) and `SavedLocationRepository`. |
| `di` | `AppContainer` (manual DI) and the shared `ViewModelProvider.Factory`. |
| `ui.theme` | Color schemes, sky palettes, glass tokens, type with tabular numerals. |
| `ui.components` | Sky, weather glyphs, chart, gauges, neighborhood map, alert banner, cards. |
| `ui.feedback` | `AndroidHaptics`, `ToneSynthesizer`, `WeatherFeedbackPlayer`. |
| `ui` | Navigation, icons, and the dashboard, locations and settings screens. |

## Build specifics

- `compileSdk 37.1`, `minSdk 33`, `targetSdk 37`. Gradle runs on JDK 21; Java and
  Kotlin bytecode target 17.
- Kotlin support is built into the Android Gradle plugin, so there is no
  `org.jetbrains.kotlin.android` plugin to apply. The Compose and serialization
  plugins set the Kotlin version for the whole build.
- Kotlin's `extraWarnings` is on, except for two style checks
  (`REDUNDANT_VISIBILITY_MODIFIER` and `CAN_BE_VAL`) that only fired on the code
  Room generates.
- `assets/basemap.mwmap` is built by `scripts/mapdata` and stored uncompressed
  (`noCompress`), because its tiles are already compressed and are read one at a
  time. The app builds and runs without it.
- Native libraries from AndroidX are packaged as they are, so no NDK is needed.
- Application id `com.github.kusl.myweather` (`…debug` for debug builds). The
  Kotlin namespace is `com.kusl.myweather` and is intentionally separate from the
  application id.
- Compose via the BOM; KSP only for Room.
- KSP writes the Room schema to `app/schemas` on every build. Commit the result.
  Never edit those files by hand.
- `assembleRelease` reads signing material from env vars or `keystore.properties`,
  falling back to debug signing when neither is present (see the root README).
- `testOptions.unitTests.isReturnDefaultValues = true` so JVM unit tests can
  touch `android.util.Log` stubs without throwing.
- The XML window theme (`res/values` + `res/values-night`) is a thin framework
  (`android:Theme.Material*`) base. It only sets the window background shown
  before Compose draws. All real theming is the Compose `MaterialTheme`.
