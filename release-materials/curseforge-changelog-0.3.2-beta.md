## 0.3.2-beta — Food Dispensing & UI Fixes

**Both client and server should update** (creative tab entries, GUI fix, train food dispensing fix).

### Fixed
- **Creative tab entries**: Food Shelf and all 16 Food Dispensers now appear in the mod's creative tab.
- **Food Dispenser GUI confirm button**: the bottom-right checkmark is now Create's real `IconButton` at the same position/icon as Create's package port screen; clicking it closes the GUI.
- **Train not loading food from dispensers**: arrival food loading now uses the actual **Create train station block position** (`lamp.trainStationPos`) when looking up bound dispensers. Before, the village station position was used, so dispensers bound to the Create station never matched and food stayed in the dispenser.
- **Stopped-train food loading**: food dispensing now also runs once per second while a train is stopped at a linked village station, covering trains already parked when the world loads and dispensers filled after arrival.
