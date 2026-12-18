# Create: Village Transit 0.3.8-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server must update** from 0.3.7-beta.

## Added
- Farmer's Delight drinks (`milk_bottle`, `melon_juice`, `hot_cocoa`) now work in the food dispenser/shelves; their custom `affectConsumer` effect applies and glass bottles are returned (meal value 0, like vanilla milk bucket).
- Kaleidoscope Tavern drink bottles and cocktail glasses (39 drinks) now work in the food dispenser/shelves: containers returned via the mod's `IHasContainer`, brewed effects applied via Tavern's own `addDrinkEffect`, data-map effects included in meal scoring, alcohol floor 24 for unbrewed/no-effect drinks.
- Food dump now reports 311 supported items (Tavern 43, Farmer's Delight 86).

## Versioning
- Version string / jar: `0.3.8-beta`; git tag: `v0.3.8` (pure numeric).