# Create: Village Transit 0.3.0-beta — Release Notes

**Minecraft 1.21.1 · NeoForge · Create 6.0.10 · optional: Create: Aeronautics (Sable)**
**Both client and server must update** (new blocks, items, data component, mixins).

## Highlights

### Food Shelf (`create_village_transit:food_shelf`)
- Holds **one non-stackable food portion**; renders it on top.
- Modelled after Create's depot (geometry + textures derived from the official Create jar at build time; only the top frame pixels are recoloured orange-yellow).
- Recipe: `create:depot` + `minecraft:bread` (shapeless).
- In the world it behaves like a plain depot (place / take). On **Create trains** and **Sable physical structures** players can right-click to eat the food (blocked when full unless the food can always be eaten; the returned container goes to the vehicle's containers, then the player, else drops).
- Drops its food when broken; supports Create wrench pickup.
- Train shelf layout and contents are stored in the world-saved `TrainManifest` (safe across unloaded chunks).

### Food Dispenser (`create_village_transit:<colour>_food_dispenser`, 16 colours)
- Modelled after Create's postbox (model + textures derived from the official Create jar at build time; black frame and flag pole recoloured orange-yellow).
- Recipe: matching `<colour>_postbox` + `minecraft:bread` (shapeless). Recolour with dye, bleach with a water bucket.
- 18-slot restricted storage (same as Create's postbox): supported foods only, one per slot, non-stackable. Opens an 18-slot (2-row) GUI on right-click.
- **Binding (postbox-style)**: sneak + empty-hand click the dispenser, then click a train station or a docking connector.
- Dispensing: at the bound station's train arrival (onto the train) or while docked at the bound connector (onto the physical structure): fills food shelves first, then packs the remaining portions and inserts them into item vaults.
- Drops contents when broken / wrench-picked.

### Packaged food
- `create_village_transit:packaged` data component + stack size forced to 1 + name "Packaged <food>"; orange-yellow frame around its GUI icon.
- Automatically unsealed when extracted from any item handler (chute, hopper, portable item interface) or when dropped (broken vault, disassembled train).

### Catering balance
- Feeding rounds: one shelf -> at most one traveller, one traveller -> at most one portion per round (fair rotation).
- Meal value = capped fill (nutrition + restored saturation) x recipe-complexity multiplier x alcohol quality multiplier + effect value (effect table by type and duration; instant/negative/probability handled; caps).
- Recipe complexity comes from the recipe graph (processing steps, ingredients, intermediate dishes, feast servings).
- Alcohols read Kaleidoscope quality / Vinery wine ageing and never score below a plain sandwich (floor configurable, default 24).
- At most 3 paid portions per traveller per trip (configurable); absolute cap 60. Debug with /cvtransit foodscore. 

### Travellers
- While a train (or an undocked physical structure) is travelling, every **10 s** (configurable: `food.feedIntervalTicks`, default 200) each shelf feeds one traveller.
- Meal score (placeholder: nutrition + 2×saturation + 4×effect count) is added to the arrival payout.
- After feeding, empty shelves are refilled from packaged food found in the vehicle's item vaults (unsealed on the way); containers owed from eaten food go into the vehicle storage or drop at the station.

### Supported food
- Vanilla: food items (incl. golden apples), potions, suspicious stew, honey bottle, milk bucket, cake.
- Farmer's Delight 1.3.4 and addons (placeable feasts resolve to their serving item), Create: Food, Create Central Kitchen, Kaleidoscope series, Let's Do: Vinery (code-driven effects via its own `applyEffects` hook).
- Blacklist: `#cvtransit:food_blacklist` (default contains `artifacts:eternal_steak`; entries are soft/optional).

## Notes / known limitations (beta)
- Tested: dedicated server smoke test (boots, recipes parse, mixins load, blocks place/update/save), client smoke test (joins, blocks load/render without missing assets).
- Food shelf contents on trains are held as Create mounted storages (FoodShelfMountedStorage), synced to clients the same way Create's depot does, so the shelf renders its food on moving trains and its contents persist in the contraption NBT. Not yet: automated in-game click-through of eating/GUI and an automated assembled-train visual check; Kaleidoscope placeable dishes use the generic food-component path.
- `DataVersion` raised to 2 (all additions are backward compatible).

## Requirements
- Minecraft 1.21.1, NeoForge 21.1+, Create 6.0.10+.
- Optional: Create: Aeronautics / Sable (for physical-structure features).