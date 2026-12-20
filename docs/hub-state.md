# The hub's state, as found in the game's code

Read from the disassembly of the pinned build's `data.win` (object `oLibrary`, the 50-cartridge hub). Names are the game's own.

| What | Where | Used for |
|---|---|---|
| The hub is up | an instance of object `oLibrary` exists | the companion shelf and INFO follow the hub only while it is up |
| The hub cursor | `global.selGame` (numeric; the grid is `CART_COLS` wide, and the object copies it to its own `selCart` every step) | the shelf follows it; a tap on a cartridge writes it (patch 0026, `pokeGlobalReal`) |
| The sort in use | `global.selSort`; the player cycles it with left and right in the sort menu, wrapping at `global.SORT_TOTAL`; it starts at `global.sortDefault` | the shelf must show the order the grid shows |
| The sorted order | the hub instance's `sortMap` (a ds_map: icon instance id to position) and `sortCategory` (a ds_list of positions), rebuilt in `oLibrary_Other_15` on every sort change | not read yet |
| Per-game text | `global.TEXT_META`, a ds_map with keys such as `game_name_N`, `game_description_N`, `game_history_N`, filled by `scrLoadInternalText` | not read yet (the INFO tab needs a string host query) |

## What the app does today

- It reads `selGame`, `selSort`, `sortDefault` and the presence of `oLibrary` through the render thread's snapshot (`HubProbe`).
- The shelf shows the default (number) order. Only while `selSort == sortDefault` does it follow the cursor and write it (`HubProbe.State.orderKnown`). Under any other sort it still scrolls and highlights, but it neither follows nor moves the hub cursor, because mapping a game to its slot would be wrong.
- To lift that limit: add a host query that reads the instance's `sortMap` entry for an icon, or the `sortCategory` list plus the icon-to-position map, and build a `HubOrder` from it. `ShelfModel.setOrder` and `HubOrder` already map by game id, so nothing else changes.
- To fill the INFO tab: add a host query for one string of a ds_map held in a global, and find how a game number maps to the `_N` suffix in `TEXT_META`.
