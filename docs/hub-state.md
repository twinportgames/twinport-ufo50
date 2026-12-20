# The hub's state, as found in the game's code

Read from the disassembly of the pinned build's `data.win` (object `oLibrary`, the 50-cartridge hub, and `oIcon`, one per cartridge). Names are the game's own. Items marked (device) are what the code says and still need a look on the Duo.

| What | Where | Used for |
|---|---|---|
| The hub is up | an instance of `oLibrary` exists | the shelf and INFO follow the hub only while it is up |
| The hub cursor | `global.selGame` is a game's `iconID`, not a grid slot: `scrSelectCart(id)` marks the `oIcon` whose `iconID` equals it as selected, and `oLibrary` copies it to its own `selCart` each step (device: whether iconIDs count from 0 or 1; the app takes the smallest iconID as the base) | the shelf follows it; a tap writes it (patch 0026, `pokeGlobalReal`) |
| The grid order under the current sort | the positions (`x`, `y`) of the 50 `oIcon` instances, read row by row (patch 0027, `peekAllInstancesReal`); `oLibrary_Other_15` rebuilds `sortMap` and `sortCategory` and moves the icons on every sort change (`global.selSort`) | the shelf mirrors the top screen's sort live (device: positions during the sort animation) |
| Name and year | `global.mGameTitle[iconID]` (string) and `global.mGameYear[iconID]`, set by each game's `scrNN_Meta` | header bars, under the shelf |
| Description and history | `global.TEXT_META`, a ds_map with `game_name_N`, `game_description_N`, `game_history_N`, filled by `scrLoadInternalText` (patch 0027, `peekMapString`). The app finds N by matching `game_name_N` to `mGameTitle[iconID]`, trying N = iconID and iconID + 1 | INFO tab |

Not read: the per-game controls text (the INFO and pause menus draw it from per-game scripts), so the CONTROLS tab still points to the game's own pause menu.

The shelf writes only `selGame`. The game's own step code moves `selCart` and the highlight; nothing here presses a button.
