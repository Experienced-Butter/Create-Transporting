# Create: Village Transit 0.3.15 — First Stable Release (v0.3.x)

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics + Sable**

This is the first release (non-beta) of the v0.3.x line. Version string / jar no longer carry `-beta`.
**Both client and server must update.** Back up worlds and the server config (`config/create_village_transit-server.toml`) before upgrading.

## Included in the 0.3 line
- Village stations, platform lamps with independent village/station link limits (64 blocks each), traveller simulation, rewards/anti-farming.
- Train passenger transport with seats, food dispensers/shelves/vaults, packed meals and arrival settlements.
- Optional aviation/physical-structure transport with Create: Aeronautics + Sable: docking connectors, aircraft/ground classification, nameplate owner/rider shares, speed bonus, fatigue, hourly caps, lamp/redstone disembark boarding hold.
- Catering integrations: Farmer's Delight (+ milk bottle/melon juice/hot cocoa), Kaleidoscope Cookery, Kaleidoscope Tavern bottles/glasses, Let's Do Vinery, vanilla foods/potions/bowls/milk/honey/cake.
- Distance-based full-value meal allowance (`catering.fullMealSpeed`, `catering.overAllowanceRatio`), relaxed default caps (50000 / 300000 / 200000).
- Container return into storage/vaults (never food shelves), shelf self-clean, automatic vault stacking of returned empty containers when loading food.

## Versioning
- Release version / jar: `0.3.15`; git tag: `v0.3.15` (pure numeric; tag `v0.3.14` remains on the previous beta commit).