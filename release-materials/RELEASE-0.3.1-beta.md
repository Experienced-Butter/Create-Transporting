# Create: Village Transit 0.3.1-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server must update** from 0.3.0-beta (new coin recipes, Trade Station GUI/menu sync changes).

## Changes since 0.3.0-beta

### Trade Station output coin selector
- Withdraw mode now has a dropdown in the GUI to select exactly one coin type to mint.
- Powered stations mint only the selected coin (up to `economy.maxMintPerRefill` per refill tick; tops up matching stacks first, then empty coin slots).
- Changing the selected coin while powered in withdraw mode triggers one refill immediately.
- Deposit mode is unchanged: all coins placed in the station are deposited when powered.
- Selected coin is stored in NBT (`OutputCoin`); old stations default to Copper.
- GUI made taller (188px) with the player inventory moved down; dropdown list and coin icons fixed to stay inside the frame and above inventory items.

### Coin breaking recipes
- 1 Iron Coin → 10 Copper Coins
- 1 Gold Coin → 10 Iron Coins
- 1 Amethyst Coin → 10 Gold Coins
- 1 Diamond Coin → 10 Amethyst Coins
- 1 Emerald Coin → 10 Diamond Coins
- 1 Netherite Coin → 10 Emerald Coins
All shapeless crafting recipes; no reverse recipes.

## Dev tooling (not shipped)
- `create_village_transit_debug` bumped to 0.1.1 (debug addon module only, never part of the release jar):
  - `/cvdebug config list|get|set|reset <key> [value]` edits any server config at runtime (validated, saved, re-baked).
  - Test-env server start auto-sets `village.minStationSeparation=0` and `village.oneStationPerVillage=false`.

## Versioning
- Mod version strings, display names and jar names carry the status suffix: `-alpha`, `-beta`, or no suffix for release (current: `0.3.1-beta`).
- Git tags use the pure numeric version only (no `-beta`/`-alpha` suffix): published 0.3.0-beta is tag `v0.3.0` (commit `b09ba1c`), and this release is tag `v0.3.1`.
- Each tested change increments the smallest version number (0.3.0-beta → 0.3.1-beta), and the git tag matches that release commit exactly.