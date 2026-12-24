# Privacy

MyWeather is built to be private by construction, not by policy.

## No tracking, no third parties

- **No analytics or telemetry** of any kind leaves the phone.
- **No Google Play Services, Firebase, or Google Sign-In** is included. Location
  uses the Android framework's `LocationManager` directly.
- **No advertising, no crash reporting, no remote config.**
- The **only** network endpoint contacted is `https://api.weather.gov`.

You can confirm this from the dependency list in `gradle/libs.versions.toml` and
the permissions in `AndroidManifest.xml`.

Android itself decides who answers a location request. On many phones the
system's "fused" and "network" providers are supplied by the phone maker or by
Google. MyWeather doesn't choose or bundle them. If you'd rather not involve them,
deny the permission and enter coordinates instead.

## Permissions

| Permission | Why | Notes |
| --- | --- | --- |
| `INTERNET` | Fetch forecasts from NWS | The only network use. |
| `ACCESS_NETWORK_STATE` | Show whether the phone is online | |
| `ACCESS_COARSE_LOCATION` | Optional: load the forecast for where you are | **Coarse only.** No fine location, no background location. The app is fully usable if you deny it. |
| `VIBRATE` | Small taps when you scrub the chart, refresh or explore | Never asked for at runtime and gives access to no data. Turn it off in Settings. |

## Your data stays on the phone

- Saved locations and cached weather live in a local database. Settings live in
  DataStore.
- The database, **including saved locations**, is excluded from Android cloud
  backup and from device-to-device transfer. Settings are not excluded.
- Using your location saves that place to your list, once. You can delete it.

## Export and import

Because saved locations aren't backed up, you can export them to a JSON file from
Locations or Settings. You choose where the file goes with Android's file picker,
and nothing is uploaded by MyWeather. The file holds each place's name,
coordinates, creation time and id, so treat it like any file that says where you
live. Import only adds places you don't have. It never changes or removes any.

## Diagnostics

Settings shows the last 200 events so you can report a problem. They are kept in
memory, disappear when the app closes, and are copied only when you press
**Copy all**. Coordinates are shortened to one decimal place (about 11 km) before
they are recorded. Read what you copy before you share it, because grid squares
and station names still show the general area.

In debug builds, Android's Logcat also shows full request URLs.

## The User-Agent you send

NWS asks every client to identify itself and give a contact, so they can get in
touch instead of blocking requests. The default names the app and links to its
source code, with nothing about you. You can write your own in **Settings**. If you
add your email address, NWS will see it with every request. It is sent only to
`api.weather.gov`.

## What NWS receives

When you request a forecast, NWS necessarily receives the coordinate or grid
square you asked about, your User-Agent and your IP address, like any request to
its public API. MyWeather adds nothing beyond that. See the
[NWS API documentation](https://www.weather.gov/documentation/services-web-api)
for their terms.
