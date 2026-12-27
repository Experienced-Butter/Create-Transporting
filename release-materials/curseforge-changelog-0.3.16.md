## 0.3.16 — 2026-12-19

### Fixed — decorative passenger villagers remained after a loaded train was dismantled
- `SeatNpcs` spawned decorative villagers as `CarriageContraptionEntity` passengers; when a train was dismantled the carriage entity disappeared without `SeatNpcs.sync` running, leaving the villagers behind in the world.
- Every decorative passenger now stores its train UUID (`create_village_transit_train` on its persistent data).
- When `TrainTracker` detects a vanished/dismantled train it discards all decorative passengers belonging to that train (`SeatNpcs.discardForTrain`).
- Added a once-per-second orphan sweep (`VillageTransitService` → `SeatNpcs.discardOrphans` on each loaded level): any tagged decorative passenger whose vehicle is missing/removed, no longer a `CarriageContraptionEntity`, or whose `trainId` is no longer in `Create.RAILWAYS.trains` is discarded. This also cleans up stray entities already left behind by older builds when their chunk loads.
