# Dotboard: live UK train times for Android Auto

**National Rail live departure boards on your Android Auto car screen, styled like a station dot-matrix board.** Free, and no API key needed.

**Website and download: [mickeywilko.github.io/dotboard](https://mickeywilko.github.io/dotboard/)**

## Why it exists

I wanted to glance at the dashboard and see the train times for the stations near me. Nothing like that existed for Android Auto, so I built Dotboard: real-time National Rail departures for every station in Great Britain, right on the car screen.

Built by me and Uncle Claude.

## What it does

- **In the car:** the next 3 departures from the **5 nearest stations**, plus your **favourite stations** (listed first, whatever the distance). Times are amber like a real board, with green for on time and red for delays and cancellations.
- Tap a station for up to 10 departures, platforms and disruption messages. Tap a train for its calling points.
- **★** hides or shows your favourites, and the **clock** switches between departure times and minutes to go.
- **On your phone:** a dot-matrix departure board for your favourite stations, plus a list to add them.

No account, no ads, no tracking. Your location stays on your phone; only station codes are sent to fetch departures. See the [privacy policy](https://mickeywilko.github.io/dotboard/privacy.html).

Data: Darwin, via the [Rail Data Marketplace](https://raildata.org.uk). **Powered by National Rail Enquiries.**

---

## Install it

**You don't need your own API keys.** The app gets its train data through the Dotboard server (a small Cloudflare Worker run by me), which holds the National Rail keys. Just install and go.

Dotboard isn't on the Play Store yet (I'll try to get it listed there), so for now you install the APK yourself:

### 1. Install the app on your phone

1. On your Android phone, download **[dotboard.apk](https://github.com/mickeywilko/dotboard/releases/latest/download/dotboard.apk)** from the [latest release](https://github.com/mickeywilko/dotboard/releases/latest).
2. Open the downloaded file. Android will ask to allow installs from your browser or Files app: choose **Settings**, turn on **Allow from this source**, then go back and tap **Install**.
   - If Play Protect warns about an unknown app, tap **More details → Install anyway**. It warns about every app that isn't from the Play Store.
3. Open **Dotboard**, allow location, and star any favourite stations in the **Stations** tab.

Needs Android 10 or newer. To update, install a newer APK over the top; your favourites are kept.

### 2. Let Android Auto show it

Android Auto hides apps that didn't come from the Play Store until you allow them. You only do this once:

1. Open **Android Auto** settings on the phone. On most phones it's under **Settings → Connected devices → Android Auto** (or search settings for "Android Auto").
2. Scroll to the bottom and **tap Version 10 times**. Accept the prompt to turn on developer mode.
3. Tap **⋮ (top right) → Developer settings** and turn on **Unknown sources**.
4. Connect to your car. **Dotboard** appears in the Android Auto app launcher. If it doesn't, unplug and reconnect, or check **Customise launcher** in Android Auto settings.

### Trouble?

- **"Location is off"** in the car: open Dotboard on the phone and allow location. Favourites still work without it.
- **"Departures are unavailable"**: no signal, or the data service is down. It tries again every minute.
- Problems or ideas: [open an issue](https://github.com/mickeywilko/dotboard/issues).

---

# For developers

Building your own copy? Release APKs (like the ones above) talk only to the Dotboard proxy and carry no National Rail keys. The proxy's app token isn't in this repo, so a build from source needs either your own Rail Data Marketplace keys (direct mode) or your own proxy deployment (see **Proxy server** below).

## 1. Setup

You need:

- **Android SDK** (Android Studio installs one). The build downloads the platform it needs.
- **JDK 17 or newer**. Android Studio's bundled JDK works.
- **Rail Data Marketplace subscriptions** (free) to *Live Departure Board* and *Service Details*. Each has its own key and URL, on the product's **API access** tab.

Copy `local.properties.example` to `local.properties` in the project root and fill it in:

```properties
sdk.dir=D\:\\Android\\Sdk
rdm.departures.url=https://api1.raildata.org.uk/1010-live-departure-board-dep1_2/LDBWS/api/20220120
rdm.departures.key=YOUR_LIVE_DEPARTURE_BOARD_CONSUMER_KEY
rdm.service.url=https://api1.raildata.org.uk/1010-service-details1_2/LDBWS/api/20220120
rdm.service.key=YOUR_SERVICE_DETAILS_CONSUMER_KEY
```

- The URLs stop at the API version (`.../api/20220120`). The app adds `GetDepartureBoard/{crs}` or `GetServiceDetails/{id}` itself.
- Use the **consumer key**. The consumer secret isn't needed.
- `local.properties` is git-ignored. **Never commit it.** The keys are compiled into the APK through `BuildConfig`, so don't share APKs built with your keys.

### Check the API works (optional)

```powershell
python scripts/test_api.py BTN --service
```

This prints the Brighton board and the first train's details. It reads the same `local.properties` (or the environment variables `RDM_DEPARTURES_URL`, `RDM_DEPARTURES_KEY`, `RDM_SERVICE_URL` and `RDM_SERVICE_KEY`). Add `--save` to refresh the sample responses in `app/src/test/resources/`.

---

## 2. Build

On Windows, use the build script:

```powershell
.\build.ps1            # unit tests + debug APK
.\build.ps1 install    # build and install on the USB-connected phone
.\build.ps1 test       # unit tests only
```

It finds a JDK 17+ and the Android SDK, and works around two problems seen on the dev PC:

1. `~\.gradle\gradle.properties` pins `org.gradle.java.home` to JDK 11, which this Gradle version can't run on. The script passes a newer JDK on the command line instead.
2. Java 16+ can fail with *"Unable to establish loopback connection"* when the user's temp path contains a space. The script points Java's socket temp folder at `.gradle\ux` instead.

Elsewhere, or from Android Studio, the usual Gradle commands work:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

Debug builds use the same app ID as releases and, once the release keystore is set up (below), the same signing key. So a test build installs over the released app, keeping its favourites, and there's only ever one Dotboard on the phone. Without the keystore they're signed with the standard debug key, so uninstall a released copy first.

`dotboard.demo.location=lat,lon` in `local.properties` makes debug builds pretend to be there (used for the website screenshots, at Brighton). Release builds ignore it.

The website is plain HTML in `docs/`, published by GitHub Pages.

### Release builds

```powershell
.\build.ps1 :app:assembleRelease
```

Release APKs are signed with a keystore named in `local.properties` (`dotboard.release.store`, `.password`, `.alias`). Keep the keystore outside the repo and back it up: updates must be signed with the same key, or phones refuse to install them over the old version. Set `dotboard.proxy.url` and `dotboard.proxy.token` first, so the release doesn't contain your RDM keys. Bump `versionCode` and `versionName` in `app/build.gradle.kts` for each release.

---

## 3. Install a development build

1. **Turn on USB debugging.** Go to Settings → About phone and tap **Build number** 7 times. Then go to Settings → System → Developer options and turn on **USB debugging**.
2. **Connect** the phone by USB and accept the *Allow USB debugging* prompt.
3. **Install:**
   ```powershell
   .\build.ps1 install
   ```
   or install an existing APK:
   ```powershell
   adb install -r app\build\outputs\apk\debug\app-debug.apk
   ```
   (`adb` is in `<sdk>\platform-tools`.)
4. **Set up the app:** open **Dotboard** on the phone, allow location, and add any favourite stations.

### Let Android Auto show the app

Android Auto hides sideloaded apps until you allow unknown sources:

1. Open **Android Auto** settings on the phone. On some phones it's under Settings → Connected devices → Android Auto.
2. Scroll to the bottom and **tap the Version number 10 times**. Accept the prompt to turn on developer mode.
3. Open **⋮ → Developer settings** and turn on **Unknown sources**.
4. Connect to the car. **Dotboard** appears in the app launcher.

---

## 4. Test without a car: Desktop Head Unit (DHU)

The DHU shows the car screen in a window on your PC, driven by your phone.

1. **Install the DHU (once):**
   ```powershell
   & "<sdk>\cmdline-tools\latest\bin\sdkmanager.bat" "extras;google;auto"
   ```
2. **Start the server on the phone:** in Android Auto developer mode (see above), open **⋮ → Start head unit server**.
3. **Forward the port and run the DHU:**
   ```powershell
   adb forward tcp:5277 tcp:5277
   & "<sdk>\extras\google\auto\desktop-head-unit.exe"
   ```
   Keep its console window open, because the DHU exits when its input closes.
4. Open **Dotboard** from the DHU's launcher. Click in the window to tap.

Useful DHU console commands:
- `day` / `night`
- `restrict all` (simulate driving)
- `screenshot file.png`
- `help`

**If the DHU says "Waiting for phone...":** the phone's head unit server has stopped, which usually happens after a disconnect. Choose **Stop head unit server** then **Start head unit server**, and run the DHU again.

---

## Project layout

```
app/src/main/java/uk/dotboard/
  DotboardApp.kt               AppContainer: the shared repositories and data source
  data/
    DepartureSource.kt       Interface the UI and domain code use
    DarwinDirectSource.kt    Direct Rail Data Marketplace implementation (Ktor + OkHttp)
    darwin/                  Raw Darwin JSON shapes and the mapper to our models
    CachingDepartureSource.kt  30 s per-station cache (wraps any DepartureSource)
    StationRepository.kt     Bundled station list: nearest(), search(), byCrs()
    SettingsRepository.kt    DataStore: favourites, showFavourites
    LocationSource.kt        Fused Location Provider as a Flow
    model/                   Station, StationBoard, Train, ServiceDetail, CallingPoint
  domain/
    BoardBuilder.kt          Favourites + nearest, deduped, truncated to the car's row limit
    DepartureFormatter.kt    Car text: "14:02 Victoria P3 · 14:10 Lewes +3 · ..."
  car/                       Android Auto: service, BoardScreen, StationDetailScreen, ServiceScreen
  phone/                     Compose phone UI: permissions, favourites, toggle, About
app/src/main/assets/stations.csv   crs,name,lat,lon for ~2,600 GB stations
scripts/
  test_api.py                API smoke test
  build_stations.py          Rebuilds stations.csv from NaPTAN
  make_icon.py               Builds the launcher icon from art/dotboard-icon.png
proxy/                       Cloudflare Worker that holds the RDM keys (see below)
```

- **Data source:** UI and domain code only see `DepartureSource` and our own models. The proxy mirrors the RDM URLs, so the same `DarwinDirectSource` talks to either; the build picks which (see the next section).

## Proxy server (for sharing the app)

Builds you give to other people must not contain your RDM keys: anyone can extract them from an APK, and all use would count against your account. Instead, `proxy/` is a small Cloudflare Worker that holds the keys, and the app talks only to it.

- **Endpoints:** `GET /departures/GetDepartureBoard/{CRS}?numRows=N` and `GET /service/GetServiceDetails/{id}`, the same shapes as RDM.
- **Auth:** the app sends a shared token as `x-apikey`; the Worker swaps in the real RDM key. The token only deters casual use, since it's in the APK too.
- **Caching:** boards 30 s, calling points 2 min, shared by all users, so RDM usage grows with stations looked at, not users.
- **Reserved codes:** Bingham, Connel Ferry and Parton are built from neighbouring stations' boards (see **Station data**).
- **Limits:** valid station codes only, at most 10 rows, 120 requests a minute per client.
- **Live:** `https://dotboard.dotboard-proxy.workers.dev`.

**Build the app against the proxy:** in `local.properties` set `dotboard.proxy.url` to the Worker's address and `dotboard.proxy.token` to its `APP_TOKEN`. With the URL set, the build leaves the RDM keys out entirely. Leave it blank to call RDM directly with your own keys.

**Work on the proxy** (needs Node.js):

```powershell
cd proxy
npm install
npm test                 # unit tests (vitest)
npx wrangler dev         # runs locally on :8787; reads secrets from proxy/.dev.vars
npx wrangler deploy      # publishes; sign in first with: npx wrangler login
```

`proxy/.dev.vars` (git-ignored) holds `DEPARTURES_KEY`, `SERVICE_KEY` and `APP_TOKEN`. Upload them to Cloudflare with `npx wrangler secret bulk .dev.vars`. To change the token, update it there and in `local.properties`, upload, and rebuild the app; older builds then stop working.

### Car behaviour

- **Refresh:** every 60 s and when you move more than 500 m, only while the board is on screen. The phone Boards tab also has a ↻ button.
- **Car buttons:** ★ shows or hides favourites; the clock switches between departure times and minutes to go (also on the phone, and saved). Android Auto allows only two header buttons here.
- **Templates:** every state uses `ListTemplate`, and updates use `invalidate()`, so refreshes don't use up Android Auto's limit on screen changes.
- **Row limit:** rows are limited to the car's list limit (`ConstraintManager`). Favourites come first, so they're kept.
- **Failures:** a station that fails to load shows **Unavailable** without affecting the others.

---

## Station data

`app/src/main/assets/stations.csv` is generated from **NaPTAN** (Department for Transport), ATCO area 910 (National Rail), using the XML export because it includes CRS codes. To rebuild it:

```powershell
python scripts/build_stations.py
```

If the download fails, save this file and pass it in with `--input`:
`https://naptan.api.dft.gov.uk/v1/access-nodes?atcoAreaCodes=910&dataFormat=xml`

NaPTAN lists a few codes that Darwin can't serve: second codes for parts of stations (St Pancras low level, the Elizabeth line platforms at Paddington, and so on), and heritage railways. These are left out via `EXCLUDE` in `build_stations.py`, so they never show as "Unavailable".

Bingham (`BIN`), Connel Ferry (`CON`) and Parton (`PRN`) are a special case: RDM's web server treats those codes as reserved names and answers 404, however they're written. The proxy builds their boards from neighbouring stations instead (trains from Nottingham and Grantham that call at Bingham, and so on; see `proxy/src/reserved.ts`). Builds that call RDM directly show them as unavailable. After rebuilding, check for new ones with:

```powershell
python scripts/check_stations.py
```

The station data contains public sector information licensed under the Open Government Licence v3.0.

---

## Tests

```powershell
.\build.ps1 test
```

The JVM unit tests cover:
- `nearest()` and `search()`, including against the real CSV
- Darwin JSON parsing, using saved real responses
- the HTTP source: URLs, keys, and isolating per-station failures
- the 30 s cache
- `BoardBuilder` merge, dedupe, toggle and truncation
- settings
- the car text formatting
- the phone dot-matrix font and board layout

The proxy has its own tests: `cd proxy; npm test`.

## Out of scope (for now)

Arrivals boards, journey planning, notifications.
