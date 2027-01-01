# MoraTV Agent Handoff

- **Updated:** 2027-01-02
- **Branch / Worktree:** `Kotlin_optimized`
- **Last Agent:** Junie

## Current Goal

The UI theme selector offers **Classic** and **Frosted Glass** (stored as `classic2`). Frosted Glass enables backdrop blur on supported launcher surfaces; Classic uses tinted surfaces without backdrop blur. Accent palettes are configured separately from the UI theme.

## Completed Changes

- **Live TV Guide Page Restoration & Direct Launcher Entry Points:**
  - Integrated `GuideActivity.java` (full-screen TV guide with live video preview, TiviMate-style grid, country/category/language filters, channel zapping, and see-through guide overlay).
  - The **`Live TV Guide`** shortcut opens the guide from the homepage shortcut panel ([HomeOverlays.kt](file:///C:/Users/AndreasM/StudioProjects/MoraTV/launcher-compose/src/main/java/com/moratv/home/HomeOverlays.kt#L272-L274)).
  - `LiveTile` is in the Streaming Services home row, and Settings also provides an **Open TV guide** action; there is no separate Live TV pill in the homepage top bar.

- **Frosted Glass Settings Panel Restyle:**
  - In Frosted Glass (`classic2`), the Settings panel is now an in-process overlay on Home (rendered inside `MainActivity` `HomeScreen`) and styles the panel with a 22 dp radius and a 35% `#1B1E28` tint, and punches a matching rounded cutout in the click-to-dismiss dim scrim so Home's blurred backdrop shows through the panel, matching the homepage quick-settings panel.
  - In Frosted Glass the panel reuses Home's captured backdrop layer (`GenTvGlassPanel` with `backdrop != null` renders `GlassBackdropBlur` plus the glass tint over the blurred layer), so the real blur is a Compose `RenderEffect` blur and works on TVs where system window blur (`FLAG_BLUR_BEHIND`) is disabled (`mBlurEnabled=false` in SurfaceFlinger). Classic still passes no backdrop and keeps the previous opaque panel/gradient look.
  - The SettingsActivity class remains only as a trampoline for external launches: it immediately starts `MainActivity` with `EXTRA_OPEN_SETTINGS` and finishes.
  - Settings server lifecycle (`AddonServer` for addon/TMDB) moved to `MainActivity` (`startSettingsAddonServer`/`stopSettingsAddonServer`/`startSettingsTmdbServer`/`stopSettingsTmdbServer`); `SettingsScreen` stops them in `DisposableEffect` on dispose.
  - Both themes use the same `GenTvGlassPanel` call (Frosted sets `showGleam = false` and a 1 dp edge; Classic keeps the previous gleam and 1.5 dp edge) so changing the Theme row does not replace the panel composition and drop D-pad focus. `GenTvGlassPanel` gained an optional `edgeWidth` parameter defaulting to 1.5 dp.
  - Classic keeps the existing opaque `panelBg` look and right-to-left gradient scrim unchanged.
  - Settings rows keep their 14 dp radius and 10% white fill with 18% white edge, matching the quick-panel tile tint/border style.

- **Settings Panel Rounded Corner Standardization:**
  - Standardized setting row corner radius to **14 dp** across all setting rows (`ChoiceSettingRow`, `ToggleSettingRow`, `ReorderableToggleSettingRow`, `ActionSettingRow`).
  - Updated `GenTvPillRow` in [GenTvGlass.kt](file:///C:/Users/AndreasM/StudioProjects/MoraTV/glass/src/main/kotlin/com/moratv/glass/GenTvGlass.kt#L293) to use configurable `radius = 14.dp` (instead of hardcoded `RoundedCornerShape(50)` capsule pills), preventing focused rows from morphing into stadium shapes.
  - `SettingsRowSurface` uses `GenTvGlassPanel` with the configured row radius; choice rows clip interaction bounds to the same rounded shape and avoid the default rectangular ripple.

- **Color Accent and Home Effects:**
  - `SettingsActivity.kt` combines accent selection into a **Color Accent** row with an expandable D-pad palette. Its switch is status-only; selecting **None** disables accent coloring, while selecting a built-in color (such as Haze or Bloom) enables it. D-pad Down from Theme enters the Color Accent row.
  - The Home effect picker offers Off, Snow, Rain, Fireflies, and Stars. `HomeEffect.kt` keeps the selected effect visible when the activity is resumed, uses preallocated particle arrays, and adjusts rain density based on weather (with a default intensity in clear/unavailable conditions).
  - `U.kt` documents the persisted Home effect IDs: `0` off, `1` snow, `2` rain, `3` fireflies, and `4` stars.

- **Rounded Surface Clipping (Classic & Frosted Glass):**
  - Updated `ClassicSurface` in [ClassicSurface.kt](file:///C:/Users/AndreasM/StudioProjects/MoraTV/launcher-compose/src/main/java/com/moratv/home/ClassicSurface.kt#L27) to apply `modifier.clip(shape)` directly to the outer surface container, ensuring backgrounds and focus outlines clip cleanly to `CircleShape` and `RoundedCornerShape`.
  - `GlassBackdropBlur` in [FrostedGlass.kt](file:///C:/Users/AndreasM/StudioProjects/MoraTV/glass/src/main/kotlin/com/moratv/glass/FrostedGlass.kt#L88-L105) clips backdrop rendering to the requested shape to avoid rectangular blur bleed.
  - Removed unclipped default focus indications in `HeaderAction`, `ShortcutTile`, `RoundIcon`, and `TopPill` controls in [HomeOverlays.kt](file:///C:/Users/AndreasM/StudioProjects/MoraTV/launcher-compose/src/main/java/com/moratv/home/HomeOverlays.kt#L340-L380).

- `glass/src/main/kotlin/com/moratv/glass/GenTvGlass.kt`
  - Added `GenTvGlassPanel`, `GenTvGlassTile`, and `GenTvPillRow`.
  - `GenTvGlassPanel` accepts an optional launcher `GlassStyle` override, uses the launcher's edge/focusedEdge for the panel rim, supports an optional `edgeWidth` (default 1.5 dp), and has a transparent-style fallback for standalone panels.
  - `GenTvGlassTile` supports accent focus rings, lift/sheen focus effects, and `showEdge = false` for tiles where a white border must not appear.
  - `GenTvPillRow` supports focus-lit white fill with dark ink, steppers, chevrons, check marks, disabled states, and custom modifiers.
  - `GenTvGlassPanel` remains used by Settings surfaces in both themes and the All Apps options dialog; the old `GenTvGate` theme gate has been removed.
  - The legacy native/liquid-glass implementation was removed; Frosted Glass uses the shared clipped backdrop blur implementation in `FrostedGlass.kt`.

- `launcher-compose/src/main/java/com/moratv/home/HomeOverlays.kt`
  - Top-bar controls, shortcut panel, memory panel, get-started dialog, and setup step use the Classic surface components.
  - The get-started dialog retries its initial focus request up to 10 times at 80 ms intervals until its target is attached, selecting the first incomplete setup step or Done.
  - The dialog is a focus group with a cancelled exit destination, keeping D-pad navigation inside the panel instead of allowing focus to escape to homepage tiles.
  - D-pad Down from the selected setup action reaches Later; further Down presses remain within the dialog.
  - The shortcut panel uses a compact two-column, four-row layout with date/time header actions, system/launcher shortcuts, and an ad-blocking status footer.
  - Top-bar controls preserve explicit D-pad focus links and map Down to the first available home tile via `downFocus`; while the get-started dialog is open, the top bar is non-focusable. The quick settings panel uses a satin-tinted surface in Classic and backdrop blur in Frosted Glass.
  - The stored UI theme ID for Frosted Glass remains `classic2`.

- `launcher-compose/src/main/java/com/moratv/home/ClassicSurface.kt`
  - Draws the tinted surface beneath a single clipped rounded boundary to avoid rectangular tint bleed in the Classic quick-settings panel.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - Homepage tiles use `HomeClassicSurface` and shared surface-style helpers; Frosted Glass controls homepage backdrop blur.
  - Reorder mode marks the selected app/service tile with an amber tint and directional indicator.
  - Homepage tiles map D-pad up/down focus movement between visible rows via `homeRowFocus` (`upFocusRequester`/`downFocusRequester` on Continue/Service/Live/App/AllApps/Addon tiles), preserving the current item index when possible.

- `launcher-compose/src/main/java/com/moratv/home/MainActivity.kt`
  - `HeroArea` displays the featured label, title, description, and progress details in the shared home layout.
  - Home D-pad vertical navigation is explicitly mapped between visible rows, preserving the current item index when possible; Down from any top-bar control targets the first available home tile.
  - Initial focus selects the first visible tile, while startup retries stop as soon as the user begins navigating. Activity resume restores a valid saved home target or falls back to the first available tile, avoiding stale focus returning to the toolbar.
  - The homepage All Apps tile opens the categorized `AllAppsActivity`. Homepage app long-press shows a custom launcher panel with **Unpin from Home** and **Reorder apps**; D-pad left/right moves the selected app and OK/Back finishes reordering.
  - The home content column is non-focusable while the get-started dialog is open (like the app menu), so D-pad can no longer move focus out of the get-started panel's selection.
  - The Settings screen is composed in-process on Home (`HomeScreen` renders `SettingsScreen` when `state.showSettings`), reusing the captured Home backdrop layer; addon/TMDB servers for Settings are hosted by `MainActivity`.

  - Activity resume/new intent no longer restore focus to the saved home target while a modal in-process overlay is open (`HomeState.modalOverlayOpen()`), so a system dialog (for example the TV listings permission) cannot move focus out of the get-started panel.

- `launcher-compose/src/main/java/com/moratv/home/V.kt`
  - Defines the selectable **Classic** / **Frosted Glass** UI themes (`classic` / `classic2`) and loads saved UI theme and accent settings.

- `launcher-compose/src/main/java/com/moratv/home/AllAppsActivity.kt`
  - Ports the legacy All Apps page with Watch / Play / Listen / Tools / Everything else sections, 16:9 tiles, an accent backdrop glow, and banner-or-gradient/icon/label artwork.
  - Uses six columns instead of five to reduce tile size while preserving the 16:9 ratio.
  - Long-press opens a custom glass options dialog over the captured page backdrop, with D-pad-focused rows for pin/unpin, category move, hide, and app-info actions. The Move row expands to show destination groups.
  - Pinned app tiles show a home badge; pinning/unpinning updates preferences and refreshes the list. The options panel uses a translucent fill and 40 dp blur.
  - Restores focus to the first app after loading and launches selected apps on click.

- Low-memory tuning for Google TV devices reporting up to 2 GiB RAM:
  - `U.kt` detects total device RAM in addition to Android's low-RAM and app-heap signals and reduces the shared I/O pool to one worker.
  - `Img.kt` caps the low-memory artwork cache at 4 MiB.
  - `HomeTrailer.kt` skips optional delayed YouTube WebView trailer previews on low-memory devices.
  - `HeroWall.kt` displays static hero art without drift or cross-fades; `HomeWidgets.kt` avoids animated service artwork and fade-in on these devices.
  - All Apps and service tiles skip focus scale-up, retaining their focus indication. `MainActivity.kt` skips backdrop recording in Classic, where blur is unused; Frosted Glass still captures it.
  - `FrostedGlass.kt` remembers the blur effect by radius and density rather than recreating it during graphics-layer updates.

- MoraTV release signing:
  - The release keystore at `launcher/kit.keystore` is private and excluded from Git; never include it or signing passwords in a public commit or release source tree.
  - `launcher-compose/build.gradle.kts` reads `MORATV_KEY_ALIAS`, `MORATV_KEYSTORE_PASSWORD`, and `MORATV_KEY_PASSWORD` from the local process environment. Debug builds do not need release-signing credentials.
  - Published prerelease [v1.1.0-beta](https://github.com/andreasmasieh/MoraTV/releases/tag/v1.1.0-beta) uses `versionCode = 14` and `versionName = "1.1.0-beta"`; its signer SHA-256 is `c59871240702b7aee4587ae657747b45bbda7bc62e2028e15b8bfec3f61432ed`.
  - The older Horizon keystore is present in already-published Git history; that public history was not rewritten. The MoraTV release key is distinct and must remain local-only.
  - Published asset `MoraTV-v1.1.0-beta.apk` has SHA-256 `690750f7277e19d84d6b95b96409bbfd7e0f11675e0b5b7b23f921f57f1122cb`; it installed and launched successfully on `emulator-5554`. The physical TV was not touched.

## Open Blockers / Known Issues

- Sanitized source commit `36a6ce1` is published on `moratv/main` without the MoraTV release keystore or hardcoded password. The push used `[skip ci]` so it did not run the debug workflow that replaces `latest`; the older Horizon keystore remains in existing public history.
- GitHub currently has no release named `latest`; setup instructions that point users to that channel will not find an asset until a stable release is published.
- The Android 16 TV emulator (`Television_4K`, `emulator-5554`) has MoraTV `versionCode 14`, `versionName 1.1.0-beta` installed and launched. The physical TV was not touched.
- Physical Google TV (`192.168.1.7:5555`, Android 12): the Frosted Glass Settings panel is rendered in-process on Home (inside `MainActivity` `HomeScreen`) using Home's captured backdrop layer with `GlassBackdropBlur`, so it does not depend on the TV system's window blur (`FLAG_BLUR_BEHIND` is ignored because `mBlurEnabled=false` in SurfaceFlinger); external launches of `SettingsActivity` still work through the trampoline intent. Full visual checks and 2 GiB performance benchmarks remain open.

## Verification Status

- **Build / emulator:** `:launcher-compose:installDebug` succeeded earlier on the Android 16 TV emulator; MoraTV was launched successfully. Earlier emulator checks confirmed the All Apps long-press panel remains open after D-pad release. The MoraTV-signed release APK was installed on the emulator (`versionCode=13`, `versionName=1.0.9-beta`). Home and Settings launched without crashes; the settings rows, All Apps panel, Classic quick-settings panel, and Frosted Glass Settings panel were visually checked. Theme switching preserved focus. The latest homepage focus-navigation changes passed `:launcher-compose:assembleRelease`, were installed on `emulator-5554`, and were exercised with D-pad navigation; the launcher process was confirmed running (PID `16993`). The Get Started focus fix also passed `:launcher-compose:assembleRelease`, installed on `emulator-5554`, and was verified with the completed launcher step: initial focus landed on Set Home button, repeated Down moved to Later and stayed inside the dialog. The physical TV was not installed or changed.
- **Latest appearance/effects validation (2027-01-02):** `:launcher-compose:assembleRelease` succeeded and the release APK installed and launched on `emulator-5554`. Snow, Rain, Fireflies, and Stars were visually checked on Home; no `AndroidRuntime` errors appeared in the checked logcat. Color Accent palette behavior was exercised on the emulator in the preceding settings pass. The physical TV was not installed or changed.
- **Low-memory optimization validation:** The latest changes were included in that release build. Runtime/performance benchmarking on the physical 2 GiB TV was not performed.
- **Debug build:** `:launcher-compose:compileDebugKotlin` and `:launcher-compose:assembleDebug` passed.
- **Release signing / build:** `:launcher-compose:assembleRelease` passed; `apksigner verify --verbose --print-certs` confirmed signer `CN=MoraTV` with certificate SHA-256 `c59871240702b7aee4587ae657747b45bbda7bc62e2028e15b8bfec3f61432ed`. The uploaded release asset digest matches the local APK (`sha256:666222604613417a8ea5408f8bf91be330e3508bb340faa324b0eb887a582576`).
- **Diff check:** Release-specific files passed `git diff --check`; the full source snapshot reported one trailing blank line at `HomeState.kt:1204`.
- **Manual coverage gap:** Pin/unpin and homepage reorder were not all re-exercised end-to-end in the latest pass.

## Verification Commands

- `.\gradlew.bat :launcher-compose:compileDebugKotlin`
- `.\gradlew.bat :launcher-compose:assembleDebug`
- `.\gradlew.bat :launcher-compose:installDebug`
- `.\gradlew.bat :launcher-compose:assembleRelease`
- `adb uninstall com.moratv.home`
- `adb install launcher-compose\build\outputs\apk\release\launcher-compose-release.apk`
