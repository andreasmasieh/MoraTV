# MoraTV Agent Handoff

- **Updated:** 2026-12-30
- **Branch / Worktree:** `theme/liquid-glass-engine`
- **Last Agent:** Flint

## Current Goal

Apply the Gen TV OS glass UI (Gen TV `GlassPanel` / `AppTile` / `PillRow` look) to the MoraTV launcher homepage and Settings without breaking the existing theme rules: Classic, Frosted Glass, Liquid Glass; Frosted Glass stays flat; no white tile borders; streaming tiles keep their focus ring only; accent rules still apply (disabled accent / `mono` accent keeps green enabled toggles).

## Completed Changes

- `glass/src/main/kotlin/com/moratv/glass/GenTvGlass.kt`
  - Added `GenTvGlassPanel`, `GenTvGlassTile`, and `GenTvPillRow`.
  - `GenTvGlassPanel` now accepts an optional launcher `GlassStyle` override, uses the launcher's edge/focusedEdge for the panel rim, and has a transparent-style fallback for standalone panels.
  - `GenTvGlassTile` supports accent focus rings, lift/sheen focus effects, and `showEdge = false` for tiles where a white border must not appear.
  - `GenTvPillRow` supports focus-lit white fill with dark ink, steppers, chevrons, check marks, disabled states, and custom modifiers.

- `launcher-compose/src/main/java/com/moratv/home/HomeOverlays.kt`
  - `TopPill`, `RoundIcon`, `HeaderAction`, `MemoryPanel`, and `GetStartedDialog` now use `GenTvGlassPanel`.
  - `ShortcutPanel` panel and its child panels/buttons now use `GenTvGlassPanel`.
  - `ShortcutTile` now uses `GenTvPillRow`.
  - Remaining `GlassSurface` calls were replaced with `GenTvGlassPanel`; focus handling, click handling, and accessibility requests were preserved.

- `launcher-compose/src/main/java/com/moratv/home/HomeWidgets.kt`
  - `ContinueTile` now uses `GenTvGlassPanel`.
  - `AppTile` and `AddonPosterTile` now use `GenTvGlassTile` with `showEdge = false`.
  - `ServiceTile`, `LiveTile`, and `AllAppsTile` remain on `GlowingRimGlassCard` to preserve streaming tiles’ focus-ring-only treatment and no 3D border.

- `launcher-compose/src/main/java/com/moratv/home/AllAppsActivity.kt`
  - The back row now uses `GenTvGlassPanel`.
  - App grid items now use `GenTvGlassTile` with `showEdge = false`.

- `launcher-compose/src/main/java/com/moratv/home/SettingsActivity.kt`
  - The Settings drawer panel now uses `GenTvGlassPanel` (standalone, with a dark translucent tint fallback because the activity is translucent).
  - `ChoiceSettingRow` and `ActionSettingRow` now use `GenTvPillRow`.
  - `ReorderableToggleSettingRow` now uses an animated white-on-focus pill look with the reorder highlight preserved.
  - `DeleteChip` now uses the pill/destructive style.
  - Accent/toggle green rules remain in the toggle code paths.

## Open Blockers / Known Issues

- `launcher/kit.keystore` is modified, but intentionally left unstaged.
- The Settings activity is translucent; no cross-window blur was applied, so the Settings panel uses the dark tint fallback rather than a true blurred backdrop.
- Frosted Glass flatness, streaming tiles’ focus ring only, and accent toggle rules were not fully re-verified on a device after the latest edits.

## Verification Status

- **Build:** `.\gradlew.bat :launcher-compose:compileDebugKotlin` passed.
- **Install:** `.\gradlew.bat :launcher-compose:installDebug` passed on the emulator.
- **Visual Check:** Pending on emulator for Frosted Glass flatness, homepage glass panels, and Settings focus-lit rows.

## Next Step

1. Run `.\gradlew.bat :launcher-compose:installDebug`.
2. Launch `com.moratv.home/.MainActivity` on the emulator.
3. Open Settings via the top-left MoraTV pill.
4. Confirm:
   - Frosted Glass remains flat.
   - Streaming tiles keep their focus ring only.
   - Homepage/app tiles and Settings rows show the Gen TV glass look without white tile borders.
   - Accent disabled / `mono` still shows green toggles.
5. Update this handoff with the final visual result.

## Session Start Rules

1. Read this file in full.
2. Run `git status` and `git diff --stat` before editing.
3. Keep the existing theme/accent/flatness/focus-ring rules intact.

## Verification Commands

- `.\gradlew.bat :launcher-compose:compileDebugKotlin`
- `.\gradlew.bat :launcher-compose:installDebug`
- `adb shell am start -n com.moratv.home/.MainActivity`
- `adb exec-out screencap -p`
