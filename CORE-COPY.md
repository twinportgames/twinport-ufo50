# Shared core code, copied for now

ADR 0013 puts the shared features in a core library that every app includes. That library does not exist yet, so `core/` here is a **copy** of the engine-independent parts of `twinport-voidstranger/core` (itself a copy of `twinport-sisyphus/core`, see that repo's `CORE-COPY.md`). It should be extracted into one shared library later; until then the copies can drift.

| File in `core/` | Origin | Changes |
|---|---|---|
| `TouchControls.kt` | `twinport-voidstranger/core` | none |
| `PixelViews.kt`, `PixelFont.kt` | `twinport-voidstranger/core` | none |
| `MenuModelTest.kt`, `TouchControlsTest.kt` | `twinport-voidstranger/core` | none |
| `ControlRotation.kt`, `ControlRotationTest.kt` | **new here** | The TATE input profile: turns sticks, D-pad and face buttons for a handheld held sideways. No Android and no engine types, so core can absorb it unchanged. The decorator that applies it to the gamepad feed (`RotatingGamepadSink`) is in `app/` because it depends on the engine's `GamepadSink`. |

Not copied: the notebook (`Notebook*.kt`) and its tests, which Void Stranger uses and ZeroRanger does not.

Extraction notes: the package here is `io.github.twinportgames.core`, chosen so the move needs no rename.

## twinport-companion-focus (vendored, 2026-12-22)

`twinport-companion-focus/` is a verbatim copy of `recomp-building/android/twinport-companion-focus` (the companion window, its lifecycle, the focus guard and the Retroid focus-lock handling; ADR 0015). It replaces `core/CompanionPresentation.kt`, which is gone. Never edit the copy: change the source in the core repo and copy the directory again.
## twinport-buttons (vendored, 2026-12-22)

`twinport-buttons/` is a verbatim copy of `recomp-building/android/twinport-buttons` (ADR 0022; `BUTTONS_SOURCE` names the core commit). Refresh it with `uv run --project tools portkit sync-buttons <this repo>` from the core repo and never edit the copy. Used so far only for the companion's pad icons (`PadGlyphs`): the game keeps its own bindings, and there is no Button layout settings row yet, so the layout is always Auto.

