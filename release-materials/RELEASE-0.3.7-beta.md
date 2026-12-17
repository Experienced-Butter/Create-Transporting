# Create: Village Transit 0.3.7-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server must update** from 0.3.6-beta.

## Changed
- Platform lamp link distances are now independent: `lamp.maxVillageDistance` (lamp ↔ village station) and `lamp.maxStationDistance` (lamp ↔ train station/docking connector), both default **64** blocks.
- Full-value meal allowance now uses the **actual route distance travelled per seat** (accumulated while moving, preserved across train recomposition) instead of only the straight-line station distance; loop/curved routes now receive their proper full meal allowance.
- Added `[meal]` debug log with straight/route distance, fullMeals, overRatio and meal payout.
- `SeatDistance` is saved in the train manifest; legacy saves and aviation structures fall back to straight-line distance.

## Versioning
- Version string / jar: `0.3.7-beta`; git tag: `v0.3.7` (pure numeric).