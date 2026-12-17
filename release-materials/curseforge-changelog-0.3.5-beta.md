# 0.3.5-beta — Trade Station, Catering Fixes & Passenger Updates

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · Create: Aeronautics optional**
**Both client and server must update.**

> This upload replaces the previously removed 0.3.0-beta. Since 0.3.0-beta is no longer available on CurseForge, this changelog covers every change made since 0.3.0-beta (0.3.1-beta through 0.3.5-beta), on top of the 0.3 catering system already included in 0.3.5-beta.

## Latest: 0.3.5-beta fixes
- **Dispenser binding cancel hint**: switching away from the Food Dispenser item while a binding target is selected now shows a red action-bar warning **"Placement cancelled"** and clears the outline/connection line.
- **Disembark Passengers schedule action**: if Create triggers the action while the train has no current station yet (the short window during arrival/departure), it now waits and retries instead of being silently skipped. It executes once the train is stopped at a station; unlinked stations still do nothing and advance normally.
- **Train dismantling & packaged food**: unmounting a Create Item Vault now unseals packaged food before writing it back to the world vault, and packaged drops through `Block.popResource` / `popResourceFromFace` are unsealed too. Dismantling a train never leaves packaged food items in the world or in the restored vault.

## 0.3.4-beta
- Stopped-train boarding attempts now run **once every 5 seconds** (100 ticks) instead of every second. Normal arrival boarding is still immediate; trains already parked on world load get their first periodic attempt after 5 seconds. Forced "Disembark Passengers" still suppresses periodic boarding at that station until departure.

## 0.3.3-beta
- **Binding cancel**: switching the main hand/hotbar away from the Food Dispenser item cancels the pending binding selection.
- **Food Dispenser GUI**: any non-sneaking right-click opens the GUI regardless of the held item (including supported food); food is now stored through the GUI slots. Sneak + block item still places a block above.
- **Packaged food unsealing**: added extra unsealing safety nets on NeoForge `CombinedInvWrapper`, Create's `ItemHandlerWrapper` (Portable Storage Interface), and simulated extractions. Packaged food extracted through the Portable Storage Interface, chutes, funnels and other wrappers comes out as normal food.
- **Parked-train boarding**: waiting travellers now board trains stopped at a linked active village station even without a fresh arrival event (including trains already parked on world load).

## 0.3.2-beta
- Food Shelf and all 16 Food Dispensers now appear in the mod's creative tab.
- Food Dispenser GUI's bottom-right checkmark is now a real clickable Create button that closes the interface.
- **Fixed trains not loading food from dispensers**: the dispenser lookup now uses the actual Create train station block position instead of the village station position; bound dispensers now match on train arrival.
- Food dispensing also runs periodically while a train is stopped at a linked village station, so parked trains and dispensers filled after arrival load food without leaving and returning.

## 0.3.1-beta
- **Trade Station output coin dropdown**: withdraw mode now lets you select exactly one coin type in the GUI; powered stations mint only that coin (configurable count per refill tick, topping up matching stacks first). Deposit mode still deposits every stored coin.
- **Coin breaking recipes**: 6 new shapeless crafting recipes — 1 higher coin → 10 of the next lower coin (Iron→Copper, Gold→Iron, Amethyst→Gold, Diamond→Amethyst, Emerald→Diamond, Netherite→Emerald).
- Fixed the coin dropdown rendering above inventory items and scaled coin icons to fit inside the selector.

## Notes
- Required: Create 6.0.10 or newer (6.0.x); optional: Create: Aeronautics / Sable for physical-structure air transport.
- Both client and server must install this version (new blocks, items, data component, mixins and recipes compared to 0.3.0-beta).
- Known limitations: a few code-driven drinks (e.g. Farmer's Delight hot cocoa, Vinery juices/empty bottle) are not treated as supported foods; structure-side catering/disembark should be verified in your world.
- Report issues with `latest.log` (and `logs/create_village_transit.log` if catering debug logging is enabled) plus a short description of what you did and expected.