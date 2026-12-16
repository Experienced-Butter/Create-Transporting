## 0.3.1-beta — Trade Station & Coin Update

**Both client and server must update** (new recipes, GUI). The published `0.3.0-beta` (Catering Update) remains available on CurseForge/GitHub.

### Trade Station output coin dropdown
- Trade Station withdraw mode now has a GUI dropdown to select exactly one coin type to mint (7 coins, single selection). Powered stations mint only the selected coin, up to `economy.maxMintPerRefill` coins per refill tick, topping up matching stacks before using empty slots. Deposit mode still deposits every stored coin.
- Changing the selection while powered in withdraw mode applies one refill immediately; the selected coin persists in the block entity's NBT (`OutputCoin`, default Copper).
- GUI layout adjusted (taller panel, inventory shifted down) for the selector.

### Coin breaking recipes
- Added 6 shapeless crafting recipes: 1 higher coin → 10 of the next lower coin (Iron→Copper, Gold→Iron, Amethyst→Gold, Diamond→Amethyst, Emerald→Diamond, Netherite→Emerald). No reverse recipes.

### Fixes
- Trade station coin dropdown is rendered above inventory items (popup lifted to a higher GUI z, fully opaque background, underlying slot tooltips suppressed while open).
- Coin icons in the dropdown box and option rows are scaled to 75% to fit inside the frame.

### Dev tooling (not shipped in the release jar)
- Debug-only addon `create_village_transit_debug` bumped to **0.1.1**: `/cvdebug config list|get|set|reset` edits any server config value at runtime (validated, saved, re-baked); server start auto-sets `village.minStationSeparation=0` and `village.oneStationPerVillage=false` for testing (any distance / multiple stations per village); `/cvdebug pack`, `packitem`, `unseal` unchanged.
