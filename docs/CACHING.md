# Caching & freshness

MyWeather caches at **two levels**: a transport cache in front of *every* NWS
request, and the repository's domain cache, which knows the freshness policy for a
forecast. The goals are to be responsive, to work offline, to make as few requests
to a free public service as possible, and to **never pass off old data as new**.

## Honest ages

Every row stores when its content was really retrieved, and that time travels with
the data all the way to the screen.

| On screen | Meaning |
| --- | --- |
| `Live · 2m ago` | Came from NWS, or NWS confirmed it hasn't changed, on this load |
| `Cached · 18m ago` | A saved copy that is still within its lifetime |
| `Offline · 3h ago` | NWS couldn't be reached. This is the last good copy |

When a refresh fails, the forecast stays on screen, its label changes to
`Offline`, and a short message appears and goes away by itself.

## Tier 0: the transport cache (`HttpCacheInterceptor`)

An OkHttp **application interceptor**, installed **outermost**, so it covers every
endpoint. It is backed by the Room `http_cache` table, one row per request.

- **Key:** `"$METHOD $url"`, computed after Retrofit has built the final URL.
- **Lifetimes:**

  | Response | Kept for |
  | --- | --- |
  | 2xx / 304 | `Cache-Control: max-age`, clamped to **15 s – 6 h**; **30 min** if absent |
  | 2xx / 304 from `/alerts/` | As above, but never more than **2 min** |
  | 404 / 410 | **24 h** |
  | 408 / 425 / 429 / 5xx | `Retry-After`, clamped to **15 s – 10 min**; else **60 s** |
  | Other 4xx | **1 h** |

- **Good copies are never replaced by errors.** If a request fails with an error
  status and a good copy exists, the good copy is served as `STALE` and the row is
  left alone. The interceptor then backs off for the time in the table before it
  asks again.
- **Network failure** also serves the good copy as `STALE`. With nothing saved,
  the failure is passed on.
- **Revalidation.** An expired row with an `ETag` is sent with `If-None-Match`. A
  `304` renews the row and replays its body. If the caller set its own
  `If-None-Match`, the `304` is passed through. A `304` that matches nothing is
  never stored.
- **Refresh.** Pulling to refresh adds an internal `X-MyWeather-Refresh` header,
  which skips a fresh copy and is removed before the request leaves the phone. A
  copy less than **15 s** old is still replayed, and so is a remembered error, so
  repeated pulls don't hammer NWS.
- **Response headers** tell the repository what happened:
  `X-MyWeather-Cache` (`HIT`, `NETWORK`, `STALE`, `REVALIDATED`),
  `X-MyWeather-Retrieved-At` and `X-MyWeather-Expires-At`.
- **Housekeeping.** Bodies over **2 MB** are not stored. Rows that expired more
  than **7 days** ago are pruned about every 50 calls. If the phone's clock moves
  back, a row from "the future" counts as expired.

**Intentional divergence from RFC 9111.** A standard HTTP cache would not store
`no-store` responses. We do, because every payload is public and short-lived and
the aim is to make fewer requests.

## Tier 1: the repository's domain cache

### `coordinate → grid` metadata

`GET /points/{lat},{lon}`, keyed by the coordinate rounded to 4 decimal places and
kept for **30 days**. The row also stores `LocationSources` as JSON, so *Data
sources* is available on a cache hit and offline. A `404` or a failure falls back
to an existing row if there is one. Rows are deleted 7 days after they expire, so
places you looked up don't pile up on the phone.

### Grid forecast

`GET /gridpoints/{office}/{x},{y}/forecast`, keyed by `office/x,y`:

1. **Fresh** → return the saved forecast without a request, unless refreshing.
2. **Expired or refreshing** → conditional GET with the stored `ETag`.
   - **`304`** → extend the saved forecast's life.
   - **`200`** → save the new forecast.
   - **`STALE` from tier 0, an error, or no network** → return the saved forecast
     marked `Stale` with its original time. **Nothing is written**, so an old copy
     can't become "new" by being replayed.

The saved forecast includes the outline of its square. One saved by an older version
of the app has none, so it counts as expired and is requested without its `ETag`.
Tier 0 usually still holds the full response, so this rarely reaches NWS.

Refreshing applies to the place on screen. Its neighbors follow their normal
lifetimes.

## Supplementary data

Alerts, the hourly forecast and the latest observation are gathered at the same
time as the neighbors, and none of them can block the forecast.

- **Alerts** report whether the check worked. If it fails, the last known alerts
  stay up with a note saying how old they are and that newer ones may exist.
- **Observations** older than 90 minutes are still listed with their age, but they
  no longer supply the headline temperature.
- Looking at a neighboring square skips these requests and keeps showing the
  alerts for the original place.

## Starting up

`cachedArea` builds the whole screen from disk first, so a saved place appears at
once while the network answers. `cachedSummary` supplies the small temperature
badge on each saved location. Neither makes a request.

The dashboard refreshes quietly when it comes back to the foreground with data
more than 10 minutes old.

## The neighborhood grid

Each surrounding cell (radius 1 ⇒ 3×3, 2 ⇒ 5×5, 3 ⇒ 7×7) goes through the same
cache-aside path, with at most **four** requests at a time.

## Clearing and bounding

Expired rows are kept on purpose, because they are the offline copy. Rows that
expired more than a week ago are pruned from all three tables. **Settings → Data on this phone** shows
how much is stored and can clear it. Saved locations and settings are not touched.

## The map

The bundled map is part of the app, not a cache. It is never downloaded, isn't
counted in **Data on this phone** and can't be cleared.

## Schema

The cache shares a database with saved locations, so upgrades are real migrations.
See [ARCHITECTURE.md](ARCHITECTURE.md#database).

## What's tested

`HttpCacheInterceptorTest` runs the interceptor inside a real OkHttp client with a
fake server: replay, staleness, revalidation, refresh, back-off, the alert limit,
clock changes and a broken database. `WeatherRepositoryTest` covers the domain
flows, including that a replayed old copy is never saved as new.
`CacheFreshnessTest` covers `max-age` parsing and the constants. `WeatherDaoTest`
and `MigrationTest` run on a device.
