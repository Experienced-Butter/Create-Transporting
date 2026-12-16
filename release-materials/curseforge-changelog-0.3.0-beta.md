## 0.3.0-beta — Catering Update

**Both client and server must update** (new blocks, items, data component, mixins).

### Catering system (new)
- **Food Shelf** (`create_village_transit:food_shelf`): holds one non-stackable portion, rendered on top (flat 2D items lie flat). Recipe: Create Depot + Bread. Works like a depot in the world; on trains/structures players eat from the top face; drops its food when broken or wrench-picked.
- **Food Dispenser** (`create_village_transit:<colour>_food_dispenser`, 16 colours): 18-slot restricted storage with a Create-postbox-style GUI and a read-only address bar showing the bound target type and coordinates. Recipe: matching Create Postbox + Bread; dye recolouring in a crafting table and `create:splashing` washing back to white are supported.
- Postbox-style binding: hold the dispenser item, right-click a track-connected Create train station or a docking connector to choose/update the target, then right-click a block surface to place and bind; Shift + right-click places against a station/connector. Target-less/out-of-range/invalid placements are refused with a status hint. Binding range is configurable.
- Dispensers fill vehicle Food Shelves first on train arrival / structure docking, then pack the remaining food into Create item vaults.
- **Packaged food** (`create_village_transit:packaged`): stack size 1, name "Packaged <food>", orange-yellow icon frame. Only stored in Create item vaults; extracting it through any item handler (GUI, chutes, hoppers, belts, arms, portable interfaces, other mods' pipes) or dropping it on break/disassembly unseals it back to normal food.
- **Feeding & scoring**: each shelf feeds one traveller per round (one portion per traveller per round), every 10 s while travelling (configurable). Meal value combines fill (nutrition + saturation, capped), recipe complexity, effects and alcohol quality (Kaleidoscope quality / Vinery ageing) with a configurable alcohol floor. At most 3 paid portions per traveller per trip and a per-portion cap. Containers are returned to vehicle storage or dropped at the station. Use `/cvtransit foodscore` for the breakdown.
- Supported foods include vanilla foods/potions/stew/honey/milk/cake, Farmer's Delight and addons, Kaleidoscope series, Let's Do: Vinery, Create: Food / Central Kitchen, with `#cvtransit:food_blacklist` for exclusions.
- Shelters: eating from a shelf immediately refills it from packaged food in the vehicle's vaults; train recomposition keeps traveller/shelf/meal data per carriage.

### Disembark Passengers
- New Create train schedule action **Disembark Passengers** (`create_village_transit:disembark_passengers`): at the current village-linked station all NPC travellers get off and settle normally; players are not ejected; passengers freshly boarded at that station return to its waiting list; unlinked stations are a no-op; the schedule then continues.
- Physical structures: Platform Lamp GUI gains a **Disembark Passengers** button when bound to a docking connector; a redstone rising edge on the lamp triggers the same once per activation. Uses the same settlement rules; paused/unbound/undocked states are safe no-ops.

### UI, textures and interaction rework
- Food shelf and dispenser textures reworked with truecolour conversion / UV-region masks: shelf top frames orange-yellow; postbox hoops and flag pole orange-yellow with the small top square, red flag pixels and body colours preserved.
- Food Shelf items reuse Create's depot item transform so flat foods lie flat.
- Shelf interaction: top face only; side/bottom behave like a normal block; sneak + right-click top places a block above. Empty-hand take/put/swap works; shelf content changes sync to tracking clients immediately.
- Food dispenser GUI matches Create's postbox window (header/background/player inventory, 2×9 slots at postbox coordinates), opens with empty hand or non-food items, and supported food can be inserted directly.
- Old sneak-selection binding and right-click dye/water recolouring removed.

### Fixes
- Fixed 1.21.1 saturation semantics: fill = nutrition + saturation points (bread = 11, not 65); eating applies nutrition and saturation without doubling.
- Recipe complexity ignores storage-unpacking recipes and plain storage-block recipes, so raw ingredients no longer inflate cooked dishes.
- Fixed HUD translation keys (no more raw `create.message...` keys), shelf clearing sync, dispenser GUI with held item, and food shelf 2D orientation.

### Configuration and debugging
- All catering tunables moved to server config `catering.*` (including `dispenserBindRange`, complexity/quality/effect weights, alcohol words and quality tiers).
- New `debug.*` options for feeding/refill/conversion records, with optional dedicated log file (default off; records go to `latest.log` by default).

### Trade Station output coin selector & coin breaking recipes
- Trade Station withdraw mode now has a dropdown in the GUI to select exactly one coin type to mint; powered stations mint only that coin (up to `economy.maxMintPerRefill` per refill tick, filling matching stacks or empty slots). Deposit mode still deposits every coin stored in the station.
- Added 6 shapeless crafting recipes: 1 higher coin → 10 of the next lower coin (Iron→Copper, Gold→Iron, Amethyst→Gold, Diamond→Amethyst, Emerald→Diamond, Netherite→Emerald).
### Notes
- Beta release: both client and server must update. Sable/Create: Aeronautics remain optional for air transport.
- Known limitations: a few code-driven drinks (e.g. Farmer's Delight hot cocoa, Vinery juices/empty bottle) are not treated as supported foods; structure-side catering/disembark features are new and should be tested in your world.