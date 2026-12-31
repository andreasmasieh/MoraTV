# MoraTV Agent Handoff

- **Updated:** 2026-12-31
- **Branch / Worktree:** `theme/liquid-glass-engine`
- **Last Agent:** Junie

## Current Goal

Theme mapping:
- Classic: use the default homepage UI ported from Horizon Home Launcher.
- Liquid Glass: use the liquid glass homepage UI.
- Frosted Glass: use the Gen TV OS homepage UI.

The Gen TV OS glass UI is applied only in the Frosted Glass theme.

## Completed Changes

- `glass/src/main/kotlin/com/moratv/glass/GenTvGlass.kt`
  - Added `GenTvGlassPanel`, `GenTvGlassTile`, and `GenTvPillRow`.
  - `GenTvGlassPanel` now accepts an optional launcher `GlassStyle` override, uses the launcher's edge/focusedEdge for the panel rim, and has a transparent-style fallback for standalone panels.
  - `GenTvGlassTile` supports accent focus rings, lift/sheen focus effects, and `showEdge = false` for tiles where a white border must not appear.
  - `GenTvPillRow` supports focus-lit white fill with dark ink, steppers, chevrons, check marks, disabled states, and custom modifiers.

- `launcher-compose/src/main/java/com/moratv/home/GenTvGate.kt` (new)
  - `GenTvOrSurface` and `GenTvOrTile` dispatch to the Gen TV components only when `V.isFrosted()` is true; otherwise they fall back to the original `GlassSurface` calls (using the same style/shape arguments where the original specified them).

- `launcher-compose/src/main/java/com/moratv/home/HomeOverlays.kt`
  - `TopPill`, `RoundIcon`, `HeaderAction`, the `ShortcutPanel` panel, the `MemoryPanel` (panel + free/close buttons), the `GetStartedDialog` (panel + later/done buttons), and `SetupStep` (panel + button) use `GenTvOrSurface` to retain the selected theme's surface implementation.
  - `ShortcutPanel` uses a shared compact two-column, four-row layout across themes, with date/time header actions, eight system/launcher shortcuts, and an ad-blocking status footer; tile surfaces remain theme-specific.
  - The Live TV shortcut opens the Live TV Guide; shortcut actions route through the appropriate system, launcher, or add-on destination.
  - Classic top-bar pills, round controls, header actions, and shortcut tiles use flat surfaces with a translucent white tint and thin edge; Liquid Glass and Frosted Glass keep their theme-specific styling.
  - Frosted Glass top-bar D-pad navigation uses explicit left/right focus links across the controls to keep focus from jumping back to MoraTV.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - `ContinueTile` routes through `GenTvOrSurface` (with the original `RoundedCornerShape(27.dp)` shape); Classic uses a translucent pill and a light selected pill with dark text. `AppTile` and `AddonPosterTile` route through `GenTvOrTile` with `showEdge = false`.
  - `ServiceTile`, `LiveTile`, and `AllAppsTile` remain on `GlowingRimGlassCard` to preserve streaming tiles' focus-ring-only treatment and no 3D border.
  - Liquid Glass focus uses a restrained 1.015x scale with the accent outline; the rim glow radius is clamped to fit small cards.

- `launcher-compose/src/main/java/com/moratv/home/MainActivity.kt`
  - The Classic featured block uses a concise `CONTINUE` label, a large text title (rather than a downloaded logo), and larger metadata/progress styling to match the supplied reference; Liquid Glass and Frosted Glass retain their existing sizing.
  - UI theme changes are observed through Compose state, allowing homepage pills and widgets to refresh as soon as the selected theme changes without recreating the Activity.
  - Initial home focus remains on the first Continue Watching pill; after focus moves, the saved home target (including distinct top-bar controls) is restored on activity resume or a new launcher intent, with a fallback if the previous target is unavailable.
  - The homepage All Apps tile opens the legacy categorized page in `AllAppsActivity`.

- `launcher-compose/src/main/java/com/moratv/home/V.kt`
  - The selected UI theme is stored as Compose snapshot state so composables reading the theme gates recompose immediately when `loadTheme` applies a different theme.

- `launcher-compose/src/main/java/com/moratv/home/AllAppsActivity.kt`
  - Ports the legacy All Apps page with Watch / Play / Listen / Tools / Everything else sections, five-column 16:9 tiles, an accent backdrop glow, and banner-or-gradient/icon/label tile artwork.
  - App tiles retain theme-specific `GenTvOrTile` surfaces, restore focus to the first app after loading, launch on click, and preserve the pin/category/hide/app-info long-press actions.

- `launcher-compose/src/main/java/com/moratv/home/SettingsActivity.kt`
  - The Settings drawer panel uses the same content layout and row geometry across themes while retaining theme-specific surfaces: Frosted Glass uses `GenTvGlassPanel`, Liquid Glass uses `GlassSurface`, and Classic retains the original clipped box.
  - `ChoiceSettingRow`, toggle rows, and `ActionSettingRow` share a 12 dp corner radius; their theme-specific surfaces and focus treatments remain intact.
  - Refined the Settings/glass corner treatment to avoid inconsistent over-rounded row corners.
  - After a theme change swaps the Theme row's surface, focus is requested again so the selection remains visible.
  - `ChoiceSettingRow` and `ActionSettingRow`: Frosted Glass uses `GenTvPillRow`, Liquid Glass uses `GlassSurface`, and Classic retains its existing rows.
  - Toggle rows use `GlassSurface` in Liquid Glass and retain their existing focus pill treatment and reorder highlight in Classic/Frosted Glass.
  - `DeleteChip` now uses the pill/destructive style.
  - Accent/toggle green rules remain in the toggle code paths.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - Extracted the shared `themeGlassStyle` resolver so Classic, Frosted Glass, and Liquid Glass retain their respective surface parameters outside the homepage.

- `glass/src/main/kotlin/com/moratv/glass/GenTvGlass.kt`
  - Updated Gen TV glass panel/tile corner handling alongside the shared Settings row-corner refinements.

- `launcher-compose/src/main/java/com/moratv/home/ServiceActivity.kt`
  - Restores the cinematic service-page layout: a service-branded backdrop, provider badge, left-aligned title/metadata/description, and vertically scrolling categories with horizontal portrait-poster rails.
  - Shows the focused title's wide artwork in the hero backdrop, using the same artwork fallback as the homepage and retaining the provider image when title art is unavailable.
  - Keeps the existing theme-specific tile surfaces, starts focus on the first poster, and opens a selected poster through the existing watch flow.
  - Requests bring-into-view when a poster receives focus and adds trailing rail space so focused posters remain fully visible at the right edge.

## Open Blockers / Known Issues

- `launcher/kit.keystore` is modified, but intentionally left unstaged.
- The Settings activity is translucent; no cross-window blur was applied, so the Settings panel uses the dark tint fallback rather than a true blurred backdrop.
- Frosted Glass flatness, streaming tiles' focus ring only, and accent toggle rules were not fully re-verified on a device after the latest edits.

## Save Point / Worktree

- Current branch: `theme/liquid-glass-engine`.
- Latest saved commit: `b5a1b56` (`Save All Apps and UI updates`); preceding project save points include `a5351b2` and `ffff709`.
- `launcher/kit.keystore` remains modified locally and was intentionally excluded from the saved commits; do not stage or overwrite it without explicit direction.

## Verification Status

- **Build:** `.\gradlew.bat :launcher-compose:compileDebugKotlin` passed.
- **Install:** `:launcher-compose:installDebug` succeeded on the Android 16 Television_4K emulator.
- **Theme refresh:** After making the selected theme observable, the build and install passed; MoraTV was restarted on the emulator and confirmed running (PID `11707`). Immediate visual transition across themes was not screenshot-verified.
- **Runtime commands:** `SettingsActivity` launched successfully and a D-pad RIGHT event was sent. A screenshot was captured and pulled, but runtime visual behavior was not conclusively verified.
- **Home focus restoration:** `:launcher-compose:compileDebugKotlin` and `:launcher-compose:installDebug` passed. On the Android 16 emulator, Settings was opened and exited with Back; the captured `launcher-compose/build/moratv-focus-after-settings.png` showed the saved MoraTV top-bar focus rather than the first Continue Watching pill, and MoraTV remained running (PID `13771`). This verifies the tested top-bar target only; other home targets and `onNewIntent` behavior remain unverified.
- **All Apps route and visual check:** On `emulator-5554`, tapping the homepage All Apps tile opened the legacy categorized page with Watch / Play / Listen / Tools sections, banner artwork, and initial app focus; Back returned to the homepage. Screenshot: `launcher-compose/build/moratv-allapps-tap-check.png`. MoraTV remained running (PID `15881`). A D-pad trial did not confirm All Apps reachability: DOWN left the visible selection on MoraTV, and a subsequent RIGHT focused a Latest Movies poster (`launcher-compose/build/moratv-dpad-step1.png`, `launcher-compose/build/moratv-dpad-right.png`). Remote focus navigation and remaining app actions need follow-up.
- **Streaming service page:** `:launcher-compose:installDebug` succeeded on the Android 16 Television_4K emulator. Apple TV+ initially showed the focused “Tenzing” artwork, then D-pad RIGHT changed the hero image and text to “Way of the Warrior Kid”; screenshots: `launcher-compose/build/moratv-service-selected-title-art.png` and `launcher-compose/build/moratv-service-selected-title-art-next.png`. Far-right poster visibility was previously verified; cross-theme comparison remains pending.
- **Latest saved UI changes:** The Live TV Guide shortcut and Settings/Gen TV glass corner refinements are recorded in commit `b5a1b56`. No separate emulator visual verification result for these exact refinements is recorded.
- **Quick-settings panel:** The eight-shortcut layout compiled and installed on the Android 16 emulator; `MainActivity` was relaunched and the app process was confirmed running (PID `10808`). Cross-theme visual comparison remains pending.
- **Settings focus restoration:** D-pad theme switching restored visible focus to the Theme row on the emulator.
- **Visual Check:** Still pending for quick-settings layout across themes, exact Classic reference matching, Frosted Glass flatness and top-bar focus navigation, homepage glass panels, Settings row styling, and streaming-page theme comparison.

## Next Step

1. Use the connected Android 16 Television_4K emulator (`emulator-5554`); invoke `adb` through the SDK path recorded above because it is not on `PATH`.
2. Run `.\gradlew.bat :launcher-compose:installDebug` if the latest build is not already installed.
3. Launch `com.moratv.home/.MainActivity` and verify D-pad navigation across the Frosted Glass top-bar controls and restoration after Settings returns.
4. Open Settings and change the theme; confirm focus remains visibly on the Theme row.
5. Confirm:
   - The quick-settings panel shows the same header, eight shortcuts in a two-column/four-row grid, and ad-blocking footer in every theme.
   - Classic homepage pills are transparent-tinted, with no glass effect; the focused Continue Watching pill has a light fill and dark text.
   - Classic's featured block uses the concise `CONTINUE` label, larger title, and readable progress details.
   - Frosted Glass remains flat.
   - Streaming tiles keep their focus ring only.
   - Homepage/app tiles and Settings rows show the Gen TV glass look without white tile borders.
   - Accent disabled / `mono` still shows green toggles.
   - Settings uses the same row layout and geometry across themes, including consistent 12 dp corners.
   - Liquid Glass Settings rows and drawer use the liquid surface treatment.
   - The streaming-service detail page follows the selected theme.
   - Investigate/fix D-pad reachability of All Apps from the homepage, then verify the remaining app launch / long-press actions; tap-to-open, legacy category layout, initial app focus, and Back navigation are confirmed.
6. Update this handoff with the final visual results.

## Session Start Rules

1. Read this file in full.
2. Run `git status` and `git diff --stat` before editing.
3. Keep the existing theme/accent/flatness/focus-ring rules intact.

## Verification Commands

- `.\gradlew.bat :launcher-compose:compileDebugKotlin`
- `.\gradlew.bat :launcher-compose:installDebug`
- `& 'C:\Users\AndreasM\AppData\Local\Android\Sdk\platform-tools\adb.exe' shell am start -n com.moratv.home/.MainActivity`
- `& 'C:\Users\AndreasM\AppData\Local\Android\Sdk\platform-tools\adb.exe' exec-out screencap -p`
