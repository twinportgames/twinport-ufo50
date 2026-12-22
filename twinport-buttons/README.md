# twinport-buttons

Shared Xbox / Nintendo button layouts for every Twinport app (ADR 0022). Kotlin Android library, minSdk 30, no dependencies. The core (`ButtonLayout`, `LayoutDetector`) is Android-free and JVM-tested; `LayoutPreference` and `RetroidSystemLayout` are the only Android glue. Source lives here; port repos carry a vendored copy: run `uv run --project tools portkit sync-buttons <port-repo>` and never edit the copy.

## The rules

- **A game's original controller mapping is the Xbox-layout reference.** In the Nintendo layout every gameplay action stays on the **same physical button**; only the prompts change (south shows "B", east "A", west "Y", north "X").
- **Menus bind by label:** A accepts, B backs out, in both layouts (Xbox: A = south; Nintendo: A = east).
- **Auto:** a Retroid pad (VID 0x2022, or a name starting with "Retroid") is NINTENDO (printed Nintendo-style); VID 0x057E or a "Nintendo", "Joy-Con" or "Pro Controller" name is NINTENDO; anything else is XBOX. A manual setting always wins.
- **Keycodes differ per pad (Duo check, ADR 0022).** The Retroid pad sends codes by printed label (printed A = east = `BUTTON_A`, B = south = `BUTTON_B`, X = north, Y = west), the opposite of Android's positional convention, so its `ButtonLayout` has `systemSwapActive = true`. Other pads are positional. Nintendo VID 0x057E pads may also be label-based under the hid-nintendo driver; unconfirmed, left positional (TODO).
- **Auto ignores the Quick Settings "Controller style" tile and `flip_button_layout`:** the tile flips those values but changes no keycodes. So `RetroidSystemLayout.toSystemState()` stays all-null on purpose; the manual setting covers a user who wants Xbox labels.
- **Resolve per input device, using the key event's device.** The tile re-creates the Duo's input device with a new id, and an external Xbox pad can be connected at the same time.

## Wiring: key handling

```kotlin
val pref = LayoutPreference(context)
val layouts = DeviceLayouts { pref.setting }

// InputManager.InputDeviceListener: invalidate on every change (the tile re-creates the device)
override fun onInputDeviceAdded(id: Int) = layouts.onDeviceAdded(id)
override fun onInputDeviceChanged(id: Int) = layouts.onDeviceChanged(id)
override fun onInputDeviceRemoved(id: Int) = layouts.onDeviceRemoved(id)

// In dispatchKeyEvent / onKeyDown: always the event's own device
fun layoutOf(e: KeyEvent): ButtonLayout {
    val d = e.device
    return layouts.layoutFor(e.deviceId, d?.vendorId ?: 0, d?.productId ?: 0, d?.name)
}

// Menus: by label
val b = layoutOf(event)
if (b.isMenuAccept(event.keyCode)) accept() else if (b.isMenuBack(event.keyCode)) back()
// Gameplay: by position, then your own Xbox-reference mapping
when (b.positionOf(event.keyCode)) { Position.SOUTH -> jump(); /* ... */ else -> {} }
// Prompts for the pad in use
b.labelOf(Position.SOUTH)
```

`gameplayKeyFor(position)` is the inverse of `positionOf`, for engines that want a keycode to feed their own binding table.

**Consume key-down for the back button as well as key-up.** If `KEYCODE_BUTTON_A` goes unhandled on key-down, Android's fallback turns it into `DPAD_CENTER`, which would accept under the Nintendo layout. `DeviceLayouts` recomputes when the setting changes; the listener calls above handle device changes.

## Wiring: settings row

One row drawn by the app's own UI kit, label `R.string.twinport_buttons_layout` ("Button layout"), with three choices `twinport_buttons_layout_auto`, `_xbox`, `_nintendo` ("Auto" / "Xbox" / "Nintendo"), bound to `LayoutPreference.setting` (`LayoutSetting.AUTO` is the default).

## Tests

`./gradlew :twinport-buttons:test` from `android/` (through the build lock, `--max-workers=2`).
