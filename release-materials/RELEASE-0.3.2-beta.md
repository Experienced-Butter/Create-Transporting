# Create: Village Transit 0.3.2-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server should update** from 0.3.1-beta.

## Fixes
- Food Shelf and all 16 Food Dispensers are now listed in the mod's creative tab.
- Food Dispenser GUI's bottom-right checkmark is now a clickable Create `IconButton` (same position/icon as Create's package port screen) that closes the screen.
- Food dispensers bound to a Create train station now actually load food into a train at that station: the lookup now uses the station block position (`lamp.trainStationPos`) instead of the village station position.
- Food dispensing now also repeats once per second while a train is stopped at a linked village station, so trains already parked on load or dispensers filled after arrival load food without leaving and returning.

## Versioning
- Version string / jar: `0.3.2-beta`; git tag: `v0.3.2` (pure numeric).