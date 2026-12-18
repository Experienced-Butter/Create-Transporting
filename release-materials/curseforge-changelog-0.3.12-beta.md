## 0.3.12-beta — Lamp Disembark Holds Boarding Until Connector Unlocks

### Changed
- Clicking the platform-lamp "disembark" action (or triggering it by redstone) for a docked structure now sets `LampRecord.boardingSuppressedUntilUndock`. While the docking connector stays locked, `AviationDocking` and `AviationArrival.boardWhileDocked` / arrival boarding do not board any new passengers onto that structure.
- The hold is cleared as soon as the connector unlocks/disconnects, is no longer a connector block, or the lamp is re-bound to another station/connector. The flag is persisted in the lamp record NBT.
- Log: `[aviation] boarding suspended for structure <id> until its docking connector unlocks`.

### Verified from logs
- High-altitude test now settled correctly: `[aviation] payout class=aircraft total 343 owner Dev riders 0 (0)` and `[econ] credit owner 380df991 +343`; clearance-based classification (>30 blocks) works.
- Before this fix, clicking disembark at 20:39:27 (`removed 8 settled 5 waiting 3`) was immediately followed by `boarding while docked +3` at 20:39:28/33; with this change boarding stays blocked until the connector is disconnected.
