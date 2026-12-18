# Create: Village Transit

*— Between villages, trains glide; travellers and their hopes travel far —*

Welcome to Create: Village Transit!

This mod adds village-to-village passenger transport to Create's railways, and also supports air transport with physical structures (optional dependency: Create: Aeronautics / Sable). Passenger transport follows Create's tradition of working while chunks are unloaded, with very low performance overhead.

The mod is highly configurable: most important numbers and formulas can be adjusted to give server admins and modpack authors as much freedom as possible.

**Current version: 0.3.10-beta**
**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · Create: Aeronautics optional**

---

## Core Gameplay

### 1. Traveller generation

Place a **Village Station** block in a naturally generated village (compatible with terrain mods, configurable).

The Village Station automatically surveys the village's population and professions, and uses them as the basis for generating **Travellers**.

Every traveller has a purpose and a patience value, which affect later decisions.

The station periodically refreshes travellers and keeps updating the waiting list over time.

### 2. Boarding

Place a **Platform Lamp** and bind it to a train station (or docking connector) and a village station to link them. Lamp-to-village and lamp-to-station/connector link distances are independent (both default 64 blocks).

When a train stops at the linked train station, waiting villagers will try to board.

The vehicle's passenger capacity is determined by the **Passenger Seats** placed on it — one traveller per seat. Seats already occupied by players cannot carry a traveller.

Once aboard, travellers travel with the vehicle to other areas (and across unloaded chunks).

### 3. Alighting and fares

When a train carrying passengers arrives at another train station that has a village station, travellers try to get off.

They check the linked village station and decide whether to leave based on their purpose; if they stay on board, their patience decreases. Travellers whose patience reaches zero always get off.

Fares are calculated from the straight-line distance between origin and destination, the traveller's purpose and remaining patience, and are paid directly to the train owner's wallet.

Two village stations that are too close together cannot generate fares — this prevents money farming between nearby villages.

After alighting, waiting travellers at the arrived village station try to board, forming a loop.

While a train (or an undocked physical structure) is travelling, **Food Shelves** on board periodically serve meals to passengers. Meal bonuses are paid together with the arrival fare. See "Catering" below.

### 4. Catering (new in 0.3)

Version 0.3 adds a complete catering system to make long journeys more rewarding.

**Food Shelf**

- A Food Shelf holds one non-stackable portion of food, displayed on top of it. Flat items such as bread, golden apples and honey bottles lie flat on the shelf; 3D models render normally.
- In the world it works like Create's depot: right-click the top face to take or place food; side and bottom faces behave like normal blocks; sneak + right-click the top face places a block above.
- On trains and physical structures, players can right-click the top face with an empty hand to eat the food; after eating, the shelf is immediately refilled from packaged food in the vehicle's item vaults if available.
- Recipe: Create Depot + Bread (shapeless). Breaking it or picking it up with a wrench drops the food with it.

**Food Dispenser**

- Comes in 16 colours, modelled after Create's postbox. Any dispenser can be recoloured with dye in a crafting table, or washed back to white with Create's fan washing (`create:splashing`).
- Has the same 18-slot storage as Create's postbox (2 rows of 9), accepting only supported foods, one per slot. Right-click to open a postbox-style GUI with an address bar showing the bound target type and coordinates.
- Binding works like Create's postbox: hold the dispenser item, right-click a track-connected Create train station or a docking connector to select/update the binding target, then right-click a block surface to place and bind the dispenser. Shift + right-click lets you place it against a station or connector. If no target is selected, the target is invalid or it is out of range, placement is refused with an on-screen hint. The binding range is configurable.
- On train arrival or when a physical structure docks at the bound connector, the dispenser fills empty Food Shelves first and packs the remaining food into Create item vaults.

**Packaged Food**

- Excess portions are packed as "Packaged <food>" with a stack size of 1 and an orange-yellow frame around the icon.
- Packaged food is only meant to exist inside Create item vaults. Taking it out — via the GUI, chutes, hoppers, belts, mechanical arms, portable item interfaces or other mods' logistics pipes — immediately turns it back into normal food. Breaking a vault or disassembling a train/structure also drops normal food.
- Packaged food cannot be eaten, placed on a shelf or stored in a dispenser.

**Meal scoring and feeding**

- While travelling, every 10 seconds (configurable) each Food Shelf feeds one traveller. Each shelf serves at most one traveller per round and each traveller eats at most one portion per round, rotating fairly.
- A meal's value combines fill (nutrition + saturation, capped), recipe complexity, food effects and alcohol quality. Complex dishes, positive effects and high-quality or aged drinks are worth more; alcoholic drinks never score below a configurable floor even with negative effects.
- There is no fixed 3-meal cap any more: the number of full-value portions is derived from the actual route distance travelled between origin and destination at full train speed (default 28 blocks/s = Create's default unconstrained train top speed, with a 200-tick feed interval this is one full portion per 280 blocks; configurable via catering.fullMealSpeed). Portions beyond that allowance are still paid, at a configurable ratio (default 0.5 = half value, catering.overAllowanceRatio).
- There is still a per-portion value cap. Containers left after eating (glass bottles, bowls, etc.) are returned to vehicle storage first, otherwise dropped at the station.
- Use `/cvtransit foodscore` while holding a food item to see its score breakdown. Most weights, complexity formulas, the effect weight table, alcohol words and quality tiers are configurable under `catering.*`.

**Supported food**

- Vanilla foods, potions, suspicious stew, honey bottles, milk buckets, cake;
- Farmer's Delight and addons (placeable feasts count as single servings), the Kaleidoscope series, Let's Do: Vinery (including code-driven drink effects);
- Create: Food, Create: Central Kitchen and other foods using vanilla food components;
- Foods can be excluded with the item tag `#cvtransit:food_blacklist`.

### 5. "Disembark Passengers" schedule action

A new **Disembark Passengers** action can be added to Create train schedules.

- When executed, every NPC traveller on board gets off at the currently stopped station and is settled normally; seats occupied by players are left untouched.
- Travellers who just boarded at this station return to its waiting list. If the current station is not linked to a village station, nothing happens and passengers stay on board.
- The schedule continues to its next entry immediately afterwards.

For physical structures, the Platform Lamp offers the same function: when the lamp is bound to a docking connector, its GUI has a **Disembark Passengers** button; activating the lamp with a redstone signal (once per activation) also unloads all passengers from the currently docked structure. The structure side uses the same settlement rules as trains; nothing happens if the structure is not docked, not bound, or has passenger transfer paused.

### 6. Air transport (optional)

With Create: Aeronautics (and its dependencies) installed, physical structures can carry passengers too:

- Bind the Platform Lamp's second slot to a docking connector; when a structure docks there, it is treated as arriving and starts alighting/boarding.
- Travellers sit on Passenger Seats of the structure and are rendered by the seat block entity; passengers move with the craft and survive splitting/merging structures.
- Routes are automatically classified as aircraft or ground vehicles based on travel altitude, each with its own fare multipliers, speed bonuses and anti-farming limits. Arrival fares are shared between the structure's nameplate owner and players on board.
- `/cvtransit passengers` can inspect/manage passengers on physical structures (pause/resume boarding or send passengers back to the nearest village).

---

## Economy and accidents

### Economy

Place a **Trade Station** to manage your wallet. It binds to its owner when placed and can display the owner's balance and deposit/withdraw coins as items.

The Trade Station has deposit and withdraw modes: deposit converts all coins in its storage into the owner's balance, while withdraw lets you pick one coin type from a dropdown in the GUI and mints only that coin from the owner's balance. Both modes require a redstone signal to operate.

There are 7 coin tiers — Copper, Iron, Gold, Amethyst, Diamond, Emerald and Netherite — each 10× the previous value. Higher coins can be broken down into 10 of the next lower coin in a crafting table (shapeless). Coins are intended as a material for server admins and modpack authors.

### Accidents

If a train carrying passengers derails, crashes or is dismantled, a penalty is calculated from the passengers on board and deducted from the owner's balance.

The penalty uses the same rules as arrival fares, with the accident location as the destination and the passengers' purposes treated as satisfied.

Passenger trains should therefore use signals and automation to avoid accidents.

---

## Configuration and debugging

Server config options cover village census intervals, traveller generation chance, purpose/patience weights, fare formulas, distance curves, anti-farming limits, lamp and aviation settings, catering scores, feeding interval and binding range. Under `debug.*` you can enable feeding, refill and food conversion records, optionally written to a separate log file.

See `DESIGN.md`, `AERONAUTICS-TESTING.md`, `TESTPLAN.md` and `CHANGELOG.md` in the repository for more details.

## Requirements and installation

1. Minecraft 1.21.1 with NeoForge 21.1 or newer;
2. Create 6.0.10 (or compatible 6.0.x);
3. Optionally Create: Aeronautics and Sable for air/physical-structure transport;
4. Put the mod jar into `mods/` — **both client and server must install the mod**.

## License and notes

MIT License; source code is available on GitHub. Bug reports and pull requests are welcome.

The project currently has no dedicated artist, so some art is placeholder or recoloured from Create's own assets and may be improved later.

- Source: https://github.com/Experienced-Butter/Create-Transporting
- Issues: https://github.com/Experienced-Butter/Create-Transporting/issues

## A note from the author

This mod started as a gameplay mod for the development team's own Create: Aeronautics server. Since the systems and design became fairly complete, it is now shared with the community.

The team leader is a railway enthusiast who built tens of kilometres of track on the server, only to see busy trains running completely empty — so we made trains carry villagers, and made coins a required material so the railway actually matters.

Feedback, bug reports and contributions are welcome; if you would like to help expand the mod or provide artwork, feel free to reach out.