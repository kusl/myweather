# MyWeather

A native Android weather app built directly on the U.S. **National Weather
Service (NWS) public API** — offline-first, privacy-respecting, and free of any
Google or third-party services.

MyWeather is a learning sandbox for best-practices Android engineering. It ports
the caching and grid concepts from a sibling .NET/Blazor reference dashboard
([`collabskus/weather`](https://github.com/collabskus/weather)) into idiomatic
Kotlin + Jetpack Compose.

- **Repository:** https://github.com/kusl/myweather
- **Data source:** https://api.weather.gov (no API key required)

---

## What it does

- Shows the weather **now** for a place: a measured temperature when a nearby
  station has reported in the last 90 minutes, otherwise this hour's forecast.
  The screen always says which one you are looking at and how old it is.
- Paints a **living sky** behind the forecast that follows the condition and the
  time of day. Every icon, gradient, raindrop and sound is made in code. No image
  or audio files ship with the app.
- Draws the next **24 hours** as a curve you can drag across, with a plain list
  for anyone who prefers one or uses a screen reader.
- Shows **feels like, wind, humidity, pressure and visibility** when the station
  reports them, and leaves out what it doesn't.
- Pins **severe weather alerts** above everything else. The official description
  and instructions are always shown word for word, and can be copied or shared.
- Renders a **neighborhood grid**, north up and tinted by temperature. Tap a
  square to look at the weather there, then go back.
- Keeps **saved locations**: swipe between them, star the one to open first, undo
  a delete, and export or import them as a JSON file you control.
- Works **offline**. The last forecast stays on screen with its real age, and a
  short message says the service couldn't be reached. A failed alert check never
  looks like "no alerts".
- Lets you pick **units, theme, motion, haptics and sound**, see what is stored
  on the phone, and set the **User-Agent** that NWS asks every client to send.

---

## Design at a glance

```
UI (Compose)            ViewModels              Domain                 Data
────────────────        ──────────────          ─────────────          ─────────────────────────
DashboardScreen   ───>  DashboardViewModel ───> WeatherRepository ───> WeatherRepositoryImpl
LocationsScreen   ───>  LocationsViewModel      (interface)            ├─ NwsApi (Retrofit/OkHttp)
SettingsScreen    ───>  SettingsViewModel                              ├─ Room cache (SQLite)
                        BackupViewModel    ───> BackupFileGateway      └─ LocationProvider (framework)
```

- **Single source of freshness.** `WeatherRepositoryImpl` is the only type that
  knows the caching policy: long-lived `coordinate → grid` metadata, short-lived
  forecasts honouring `Cache-Control`, conditional `If-None-Match` revalidation,
  and stale-on-error fallback. Every result carries where it came from and when. See [docs/CACHING.md](docs/CACHING.md).
- **Manual dependency injection.** A small hand-wired `AppContainer` builds the
  graph — no DI framework, to keep the dependency surface (and APK) minimal. Room
  is the only annotation processor (via KSP).
- **Interface seams** (`WeatherRepository`, `SettingsRepository`, `LocationSource`)
  keep the ViewModels unit-testable without Android.

Full write-up: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Location: graceful degradation

Location is optional and every failure mode maps to a clear, usable state — the
location call **never throws**.

| Situation | What MyWeather does |
| --- | --- |
| Permission granted, fix obtained | Loads the forecast for your position and saves the place once |
| Several providers enabled | Asks them all at once and takes the first real answer |
| No answer within 10 seconds | Uses a last-known fix if it is under 10 minutes old, otherwise says so |
| Permission denied | Shows a short message; coordinates and saved places keep working |
| Location services off / no provider | Shows a short message; coordinates and saved places keep working |
| Coordinate outside NWS coverage | Explains that NWS only covers the United States |
| Offline | Keeps the last forecast, marked with its age |

Only **coarse** location is requested (city-level accuracy is plenty for a
forecast and is the more privacy-respecting choice). There is no background
location and no fine-location permission.

---

## Privacy

MyWeather sends **no analytics or telemetry**, bundles **no** Google Play
Services / Firebase / Google Sign-In, and talks to **only** `api.weather.gov`.
The database, including saved locations, is excluded from cloud backup and
device-to-device transfer. To move saved locations to another phone, export them.
Details: [docs/PRIVACY.md](docs/PRIVACY.md).

---

## Build & run

Requirements: **JDK 21** to run Gradle (the bytecode target stays at 17) and the
Android SDK with **platform 37.1**. No local Android Studio is required: the
Gradle wrapper is committed, so the command line works out of the box.

```bash
# Debug build (installs on a device/emulator running Android 14+)
./gradlew assembleDebug

# Run the JVM unit tests
./gradlew testDebugUnitTest

# Lint
./gradlew lintDebug

# Release APK (see "Signing" below)
./gradlew assembleRelease
```

**minSdk 34 (Android 14), targetSdk 37, compileSdk 37.1**.

### Application ID

The installable application identity is **`com.github.kusl.myweather`** (debug
builds get a `.debug` suffix, so a debug and a release build can sit side by side
on one device). This is intentionally distinct from the Kotlin source namespace
`com.kusl.myweather`, which is internal and never user-visible — AGP allows the
two to differ, and changing the store-facing id does not require touching any
package declarations or imports.

### Signing

`assembleRelease` is designed to **never fail for lack of secrets**:

- If you provide signing material, the release APK is signed with your key.
- If you don't, it transparently falls back to the debug signing config so the
  build still produces an installable APK (useful on forks and in CI).
- If you name a keystore that isn't there, the build stops instead of signing with
  the wrong key.

Provide signing material either via environment variables:

```bash
export MYWEATHER_KEYSTORE_PATH=/abs/path/to/release.keystore
export MYWEATHER_KEYSTORE_PASSWORD=…
export MYWEATHER_KEY_ALIAS=…
export MYWEATHER_KEY_PASSWORD=…
./gradlew assembleRelease
```

…or via a git-ignored `keystore.properties` in the project root:

```properties
storeFile=/abs/path/to/release.keystore
storePassword=…
keyAlias=…
keyPassword=…
```

Either way, a relative path such as `release.keystore` is resolved from the
project root.

The CI build reads four repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | The `.jks` or `.keystore` file, base64-encoded |
| `MYWEATHER_KEYSTORE_PASSWORD` | Keystore password |
| `MYWEATHER_KEY_ALIAS` | Key alias |
| `MYWEATHER_KEY_PASSWORD` | Key password |

### Versioning of builds

`MYWEATHER_VERSION_CODE` and `MYWEATHER_VERSION_NAME` set the version. CI derives
both from the workflow run number, so every published APK has a strictly higher
`versionCode` than the last and Android and Obtainium see a real upgrade. Local
builds fall back to `1` and `1.0.0`.

---

## Continuous integration

Three workflows under `.github/workflows/`:

- **`ci.yml`** runs on every push and pull request, or by hand: `assembleDebug`,
  `testDebugUnitTest`, `lintDebug`. It needs no secrets and runs on forks. It also
  uploads the Room schemas that KSP exported and warns when they differ from the
  committed ones.
- **`build_apk.yml`** runs on push to `main`: builds and signs a release APK and
  publishes it as a full GitHub release tagged `v1.0.<run number>` and marked
  **latest**. Publishing is skipped on forks.
- **`instrumented-tests.yml`** is started by hand: runs the Room and migration
  tests on an AOSP emulator with no Google Play image.

All three use JDK 21, matching `gradle/gradle-daemon-jvm.properties`.

Dependency and action updates are proposed weekly by Dependabot
(`.github/dependabot.yml`).

---

## Testing

- **JVM unit tests** (`app/src/test/…`) cover everything that can be decided
  without a phone: UUIDv7 ids, UTC and human time formatting across daylight
  saving changes, weather classification against real NWS phrases, units, chart
  geometry, NWS mapping, both cache layers, the location race, backup import and
  export, tone synthesis, and the dashboard and locations ViewModels.
- **Instrumented tests** (`app/src/androidTest/…`) exercise the real SQLite
  layer: every DAO, and upgrades from database versions 1 and 2 to 3.

  ```bash
  ./gradlew connectedDebugAndroidTest   # requires a device/emulator
  ```

---

## Project structure

```
app/src/main/java/com/kusl/myweather/
├─ core/            Pure Kotlin: coordinates, grid math, ids, time, units, conditions, diagnostics
├─ domain/          Models + the WeatherRepository contract
├─ data/
│  ├─ remote/       Retrofit NwsApi, DTOs, transport cache, User-Agent, NetworkModule
│  ├─ local/        Room entities, DAOs, migrations, database
│  ├─ mapper/       DTO → domain mapping
│  ├─ location/     LocationSource, the provider race, framework LocationProvider
│  ├─ backup/       Saved-location JSON format + file access
│  ├─ cache/        Cache size and clearing
│  ├─ network/      Online/offline status
│  ├─ settings/     SettingsRepository (+ DataStore impl)
│  └─ WeatherRepositoryImpl.kt   ← the cache-aside orchestrator
├─ di/              AppContainer (manual DI) + ViewModel factory
└─ ui/
   ├─ theme/        Colors, sky palettes, glass tokens, type
   ├─ components/   Sky, glyphs, chart, gauges, cards
   ├─ feedback/     Haptics and synthesized sound
   ├─ backup/       Export/import launchers
   └─ dashboard/ locations/ settings/
```

(The `java/com/kusl/myweather/…` path is the source **namespace**, which is
separate from the installable application id — see *Application ID* above.)

A short module-level note lives in [app/README.md](app/README.md).

---

## Versioning note

The dependency and toolchain versions in `gradle/libs.versions.toml` are pinned
for reproducibility. They are meant to be bumped
over time (Dependabot does this), with CI verifying each change builds.

The catalog is the single source of truth for the Android Gradle Plugin, Kotlin,
and Compose-BOM versions — read the exact numbers there rather than trusting a
value copied into prose. CI (`.github/workflows`) is what verifies that a given
set actually builds.

---

## Attribution

Forecast data comes from the U.S. National Weather Service, a public domain U.S.
government service. The weather icons are drawn by the app. Please review the
[NWS API documentation](https://www.weather.gov/documentation/services-web-api)
and set a descriptive User-Agent (MyWeather lets you do this in Settings).
