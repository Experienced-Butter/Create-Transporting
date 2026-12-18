## 0.3.8-beta — Farmer's Delight & Kaleidoscope Tavern Drink Compatibility

**Both client and server must update.**

### Added — Farmer's Delight drinks
- `farmersdelight:milk_bottle`, `farmersdelight:melon_juice` and `farmersdelight:hot_cocoa` are now recognized as supported drinks even though they have no vanilla FOOD component.
- They can be placed in the food dispenser / shelves and eaten normally; the drink's own `affectConsumer` effect is applied to the player and an empty glass bottle is returned.
- Their meal score is 0 (like vanilla milk bucket) because their value is purely code-driven (effect removal / healing); they still feed travellers and consume normally.

### Added — Kaleidoscope Tavern drinks
- All Kaleidoscope Tavern drink bottle/cocktail block items (`DrinkBlockItem`, `CocktailBlockItem`, `SignatureCocktailBlockItem`; 39 drinks including the 37 data-mapped drinks) are now recognized as supported alcoholic drinks.
- They can be placed in the food dispenser / shelves; containers come from the mod's own `getContainerItem` (`empty_bottle` / `empty_glassware`) and are returned after eating.
- Brewed drinks apply their effects through the Tavern's own `addDrinkEffect` hook when eaten from a shelf; their data-map effects (selected by the stack's brew level) are included in the meal score, and all Tavern drinks receive the alcohol floor (24) when no effects are present.
- Food dump now reports Tavern drinks as supported: `kaleidoscope_tavern` 43/157, `farmersdelight` 86/185 (759 items, 311 supported total).
