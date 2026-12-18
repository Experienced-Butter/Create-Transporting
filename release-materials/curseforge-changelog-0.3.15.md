## 0.3.15 — 2026-12-18 · First stable release of the 0.3 line

First non-beta release after the 0.3.0-beta…0.3.14-beta iterations (version string and jar name no longer carry a `-beta` suffix). **Both client and server must update.**

### Highlights
- Village stations, platform lamps, traveller generation/purpose/patience/rewards/anti-farming; independent lamp↔village and lamp↔train station/docking connector link distances (both default 64 blocks).
- Train passenger transport: passenger seats, packaged meals, food dispensers/shelves/vaults, arrival settlement, rerouting/cancellation and train dismantle behaviour.
- Aviation / physical structures (optional Create: Aeronautics + Sable): docking connectors, structure seats/shelves, passenger transport, aircraft vs ground classification (max clearance >30 blocks = aircraft), nameplate owner/rider shares, speed bonus, route fatigue and independent hourly cap; lamp/redstone "disembark" action suspends docked boarding until the connector truly disconnects.
- Catering integrations: vanilla foods, potions/bowls/honey/milk/cake, Farmer's Delight foods and drinks (milk bottle, melon juice, hot cocoa), Kaleidoscope Cookery, Kaleidoscope Tavern bottles/glasses (39 drinks), Let's Do Vinery wines and foods; extra exclusions via the `cvtransit:food_blacklist` item tag.
- Full-value meal allowance is computed from each traveller's actual travelled route distance (`catering.fullMealSpeed = 28` blocks/s with the default 200-tick feed interval = 1 full portion per 280 blocks); extra portions pay `catering.overAllowanceRatio` (default 0.5). The old flat 3-portion cap was removed.
- Relaxed default payout caps: `reward.maxPayoutPerArrival = 50000`, `reward.hourlyCapPerStation = 300000`, `aeronautics.hourlyCapPerStructure = 200000`.
- Returned meal containers go to train/structure storage or generic containers (never food shelves/dispensers); stray non-food items on shelves are self-cleaned on the next feeding round. Food dispensers consolidate unstacked empty containers (bottles, bowls, …) in item vaults before loading food; new returned containers merge into existing stacks.

### Known limitations
- Aviation/physical structure content requires the optional Create: Aeronautics and Sable; train content requires Create 6.0.10+ on NeoForge 21.1+ (Minecraft 1.21.1).
- Third-party drinks/foods without a vanilla FOOD component and not covered by an adapter (e.g. non-drink block items) are not part of the catering system; use the `cvtransit:food_blacklist` item tag to exclude more items.
- The development debug addon `create_village_transit_debug` (`/cvdebug`) is not shipped in the release.
- The stable release has not yet had a full public multiplayer long-run; back up worlds and configs before upgrading.
