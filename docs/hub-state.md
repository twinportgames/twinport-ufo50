# The hub's state, as found in the game's code

Read from the disassembly of the pinned build's `data.win` (object `oLibrary`, the 50-cartridge hub, and `oIcon`, one per cartridge). Names are the game's own. Items marked (device) are what the code says and still need a look on the Duo.

| What | Where | Used for |
|---|---|---|
| The hub is up | an instance of `oLibrary` exists | the shelf and INFO follow the hub only while it is up |
| The hub cursor | `global.selGame` is a game's `iconID`, not a grid slot: `scrSelectCart(id)` marks the `oIcon` whose `iconID` equals it as selected, and `oLibrary` copies it to its own `selCart` each step (device: whether iconIDs count from 0 or 1; the app takes the smallest iconID as the base) | the shelf follows it; a tap writes it (patch 0026, `pokeGlobalReal`) |
| The grid order under the current sort | the positions (`x`, `y`) of the 50 `oIcon` instances, read row by row (patch 0027, `peekAllInstancesReal`); `oLibrary_Other_15` rebuilds `sortMap` and `sortCategory` and moves the icons on every sort change (`global.selSort`) | the shelf mirrors the top screen's sort live (device: positions during the sort animation) |
| Name and year | `global.mGameTitle[iconID]` (string) and `global.mGameYear[iconID]`, set by each game's `scrNN_Meta` | header bars, under the shelf |
| Description and history | `global.TEXT_META`, a struct with fields `game_name_N`, `game_description_N`, `game_history_N` (patch 0028, `peekGlobalStructString`). N is the game's `mGameID`, not the hub's id; the app finds it by matching `game_name_N` to `mGameTitle[iconID]` over N = 1..60 | INFO tab |
| Controls lines | `global.TEXT_LIBRARY`, fields `info_controls_N_n` (n = 1..12); the game's `scrStringManual` sends `game_` and `hint_` keys to TEXT_META and the rest to TEXT_LIBRARY. Tokens `[U: [D: [L: [R:` (D-pad), `[1:`..`[4:` (buttons), `[S:`/`[E:` (start) are drawn from `sJoyIconsGeneric` (frames 0-3 D-pad, 4-7 buttons, 13 start), default bindings | CONTROLS tab |
| Played look | `oIcon.dustedOff` (a GameMaker bool, patch 0029 reads it) and `oIcon.myMonoIcon` (1-based label) | shelf and INFO cartridges |

The hub is up only while `oLibrary` exists and its 50 `oIcon`s are readable: the game's title and profile screens run inside `oLibrary` with the icons gone. Filters are mirrored: a filter sets `excluded` on the icons it hides (they move to the end of the grid and draw as empty tiles but stay `visible`), so the shelf shows only icons with `excluded` false, in grid order, centred on `global.selGame` when the set changes (after OrderDebounce). When the filter hides the game under the hub's cursor, the header, name and INFO show the shelf's centred game. An empty result is an empty shelf.

Cobwebs: an unplayed icon (`dustedOff` false) draws `sIconCobwebFull` frame `iconID mod 6` over its body (oIcon Draw), so each cartridge has its own web; the companion uses the same frame.

The shelf writes only `selGame`. The game's own step code moves `selCart` and the highlight; nothing here presses a button.
