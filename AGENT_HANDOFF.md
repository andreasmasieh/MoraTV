# MoraTV Agent Handoff

- **Updated:** 2026-12-30
- **Branch / Worktree:** `theme/liquid-glass-engine`
- **Last Agent:** Flint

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
  - `TopPill`, `RoundIcon`, `HeaderAction`, the `ShortcutPanel` panel, the `MemoryPanel` (panel + free/close buttons), the `GetStartedDialog` (panel + later/done buttons), and `SetupStep` (panel + button) now route through `GenTvOrSurface` (Frosted Glass only).
  - `ShortcutPanel` uses a shared two-tile, full-height layout for Screensaver and Wi-Fi; the selected theme continues to control the surfaces.
  - `ShortcutTile` uses flat surfaces for Classic, Liquid Glass surfaces for Liquid, and `GenTvPillRow` for Frosted Glass.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - `ContinueTile` routes through `GenTvOrSurface` (with the original `RoundedCornerShape(27.dp)` shape); `AppTile` and `AddonPosterTile` route through `GenTvOrTile` with `showEdge = false`.
  - `ServiceTile`, `LiveTile`, and `AllAppsTile` remain on `GlowingRimGlassCard` to preserve streaming tiles' focus-ring-only treatment and no 3D border.

- `launcher-compose/src/main/java/com/moratv/home/AllAppsActivity.kt`
  - The back row routes through `GenTvOrSurface`; app grid items route through `GenTvOrTile`.

- `launcher-compose/src/main/java/com/moratv/home/SettingsActivity.kt`
  - The Settings drawer panel: Frosted Glass uses `GenTvGlassPanel`, Liquid Glass uses `GlassSurface`, and Classic retains the original clipped box; shared column content is hoisted into `panelColumn`.
  - `ChoiceSettingRow` and `ActionSettingRow`: Frosted Glass uses `GenTvPillRow`, Liquid Glass uses `GlassSurface`, and Classic retains its existing rows.
  - Toggle rows use `GlassSurface` in Liquid Glass and retain their existing focus pill treatment and reorder highlight in Classic/Frosted Glass.
  - `DeleteChip` now uses the pill/destructive style.
  - Accent/toggle green rules remain in the toggle code paths.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - Extracted the shared `themeGlassStyle` resolver so Classic, Frosted Glass, and Liquid Glass retain their respective surface parameters outside the homepage.

- `launcher-compose/src/main/java/com/moratv/home/ServiceActivity.kt`
  - Back, hero, and poster surfaces now route through the selected theme, including Gen TV components for Frosted Glass.

## Open Blockers / Known Issues

- `launcher/kit.keystore` is modified, but intentionally left unstaged.
- The Settings activity is translucent; no cross-window blur was applied, so the Settings panel uses the dark tint fallback rather than a true blurred backdrop.
- Frosted Glass flatness, streaming tiles' focus ring only, and accent toggle rules were not fully re-verified on a device after the latest edits.

## Verification Status

- **Build:** `.\gradlew.bat :launcher-compose:compileDebugKotlin` passed after the quick-settings panel layout changes.
- **Install (this session):** The debug app compiled and packaged successfully, but installation was blocked because no Android device was connected. The `adb` command is not available on the current PATH.
- **Visual Check:** Still pending on an emulator for Frosted Glass flatness, homepage glass panels, and Settings focus-lit rows.

## Next Step

1. Connect or start an Android emulator and ensure `adb` is available.
2. Run `.\gradlew.bat :launcher-compose:installDebug`.
3. Launch `com.moratv.home/.MainActivity` on the emulator.
4. Open Settings via the top-left MoraTV pill.
5. Confirm:
   - The quick-settings panel shows the same two full-height Screensaver / Wi-Fi tiles in every theme.
   - Frosted Glass remains flat.
   - Streaming tiles keep their focus ring only.
   - Homepage/app tiles and Settings rows show the Gen TV glass look without white tile borders.
   - Accent disabled / `mono` still shows green toggles.
   - Liquid Glass Settings rows and drawer use the liquid surface treatment.
   - The streaming-service detail page follows the selected theme.
6. Update this handoff with the final visual result.

## Session Start Rules

1. Read this file in full.
2. Run `git status` and `git diff --stat` before editing.
3. Keep the existing theme/accent/flatness/focus-ring rules intact.

## Verification Commands

- `.\gradlew.bat :launcher-compose:compileDebugKotlin`
- `.\gradlew.bat :launcher-compose:installDebug`
- `adb shell am start -n com.moratv.home/.MainActivity`
- `adb exec-out screencap -p`
