# MoraTV

MoraTV is a remote-first launcher for Android TV, Google TV, and projectors. It brings installed apps, Nuvio watch progress and streaming discovery, and a full-screen Live TV guide into one home screen, with no sponsored rows. Customize the layout and appearance on the TV; an optional Nuvio/Stremio addon can supply Live TV channels and program data.

![Home](screenshots/01-home.png)

https://github.com/andreasmasieh/MoraTV/raw/main/screenshots/moratv-demo.mp4

▶️ **[Watch the demo video](screenshots/moratv-demo.mp4)** (3 min overview of MoraTV and its TV guide)

| | |
|---|---|
| ![Settings](screenshots/02-setting.png) MoraTV settings | ![Netflix](screenshots/03-netflix-page.png) Netflix page, powered by Nuvio |
| ![Prime Video](screenshots/04-prime-page.png) Prime Video page | ![TV guide](screenshots/05-tv-guide.png) Live TV guide with live preview |

## What's inside

**MoraTV launcher** (`launcher-compose/`) is the Android app that replaces the TV's home screen. The `launcher/` folder contains shared launcher assets and helper build scripts.
- Built for remote control, with large artwork, clear focus states, and horizontal rows for browsing.
- **Continue Watching** shows Nuvio progress and remaining time, so you can pick up where you left off.
- **Streaming Services** opens Nuvio-powered pages for services such as Netflix and Prime Video, with featured titles and movie and series collections. Selecting a title opens it in Nuvio.
- **Apps** gives quick access to installed TV apps and an All Apps view. You can customize which rows appear on the home screen.
- **Live TV guide** offers a live preview, channel schedules, and filters for country, category, language, and source. It supports favourites, channel up/down, a see-through guide, and opening streams in Nuvio.
- **Quick status and controls** show memory, clock, weather, and ad-blocking status, with shortcuts for HDMI and Wi-Fi. The memory panel can show app usage and close background apps.
- **On-TV settings** let you adjust the theme, layout, home effects, and launcher setup. MoraTV can also set itself as the default Home screen and enable its Home button service.

**Live TV addon** (`livetv-addon/`): a Nuvio/Stremio addon you host free on Cloudflare.
- About 15,500 channels in 180 countries; about 7,500 have a TV guide.
- Sources: iptv-org, a validated list, Free-TV, Samsung TV Plus, Pluto TV and Roku Channel.
- Every link is test-played every 3 hours; working and sharpest links come first.
- Rows: On now, Starting soon, Tonight. Each channel page shows its schedule.
- Also gives a playlist + guide link for TiviMate / OTT Navigator.

**Nuvio setup** (`nuvio/`): my addon list in order (no keys), and my Home layout as a template (5 collections, 58 folders: Discover, Streaming Services with Netflix/Prime/Apple TV/Hulu…, Genres, Anime, Formats). This gives Nuvio's own home the same streaming-service tiles as the screenshots.

**Windows scripts** (`windows/`): install, update, switch back, ad blocking on/off, speed tweaks, XGIMI power button. Every script backs up the original setting first and has an undo.

## Set it up with Claude (easiest)

1. Download this repo (Code → Download ZIP) and unzip it on your Windows PC.
2. Open the Claude desktop app, connect that folder, and say:
   > Set up MoraTV on my TV using SETUP-WITH-CLAUDE.md
3. Claude asks which parts you want and for the keys only you have:
   - a free TMDB key;
   - optionally a NextDNS profile;
   - a free Cloudflare account for your own Live TV server.

   It then builds and installs everything, step by step, checking the TV screen as it goes.

Your keys only go into `windows/config.bat` on your PC and into your own addon links. Nothing is uploaded anywhere else.

## Set it up yourself

1. TV: enable Developer options → **Network debugging**.
2. `windows/get-adb.bat`, then `find-projector.bat`, then `setup-config.bat` (asks for the address and optional keys, and writes `config.bat` for you).
   - **Android 11+ / Google TV** (Mi Box S 2nd gen, Chromecast with Google TV, newer TVs) have *Wireless debugging* instead of *Network debugging*: run `pair-device.bat` first, it pairs with the code shown on the TV and saves the address.
3. Live TV: follow `livetv-addon/README.md` (a 5-minute Cloudflare deploy). Add the link to Nuvio and to `config.bat`.
4. Download `MoraTV.apk` from **Releases → latest** into `windows/`, then run `install-moratv.bat`.
5. Nuvio: `nuvio/addons.md` and `nuvio/README.md`.
6. Optional: `ad-block-on.bat`, `speed-up.bat`, `xgimi-power-full-off.bat`.

**Undo:** `use-original-home.bat` puts your old home screen back. `uninstall-moratv.bat` removes the app. Every tweak has an undo script. Keep the `backup` folder the scripts create.

## Building the APK

GitHub Actions builds it on every change (Releases → latest). Locally: `launcher/build.sh` (or `.\gradlew :launcher-compose:assembleDebug` on Windows / `./gradlew :launcher-compose:assembleDebug` on macOS/Linux). Requires JDK 17+ and the Android SDK (Gradle handles the Kotlin/Compose build).

Release signing requires a private `launcher/kit.keystore` and the local environment variables `MORATV_KEY_ALIAS`, `MORATV_KEYSTORE_PASSWORD`, and `MORATV_KEY_PASSWORD`. The keystore is excluded from Git; debug builds do not require release-signing credentials.

The combined launcher is distributed under GPL-3.0-only; see [`launcher/LICENSE`](launcher/LICENSE). The license text is packaged in [`launcher/assets/licenses/GPL-3.0.txt`](launcher/assets/licenses/GPL-3.0.txt). Other repository content remains under the root MIT license unless a file or subproject states otherwise.

## Credits

- Channel data: [iptv-org](https://github.com/iptv-org), [Free-TV/IPTV](https://github.com/Free-TV/IPTV), [AdeelWajid/iptv_validated_list](https://github.com/AdeelWajid/iptv_validated_list), Samsung TV Plus / Pluto TV / Roku listings via [i.mjh.nz](https://github.com/matthuisman/i.mjh.nz).
- Guides: [epg.pw](https://epg.pw), epgshare01.
- [Nuvio](https://nuvio.tv), [Nuvio Personalized](https://personalized.virtualpavi.com).
- Font: Manrope (SIL Open Font License).

Not affiliated with XGIMI, Google, Nuvio or any streaming service. The kit hosts no video; it only links to publicly available streams.

## Troubleshooting

- **`'Projector' is not recognized…` / `syntax is incorrect` / `Can't reach the projector at .`** — your `config.bat` lost its formatting (usually from editing it in a chat or a word processor). Delete it and run `setup-config.bat`.
- **Mi Box S 2nd gen / Chromecast with Google TV / other Android 11+ devices** — turn on Developer options (Settings → System → About → click *Android TV OS build* 7 times), then Developer options → *Wireless debugging* → on, and run `pair-device.bat`. The port can change after a restart; just run it again.
- **"Unauthorized"** — accept the *Allow debugging* prompt on the TV (tick *Always allow*).
