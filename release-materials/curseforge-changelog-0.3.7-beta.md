## 0.3.7-beta — Lamp Link Distances & Route-Distance Meal Allowance

**Both client and server must update** (new config keys, manifest NBT `SeatDistance`, settlement logic).

### Changed — independent platform lamp link distances
- Replaced the single `lamp.maxLinkDistance` (default 30) with two independent settings:
  - `lamp.maxVillageDistance` — maximum distance (blocks) between a platform lamp and its village station, default **64**;
  - `lamp.maxStationDistance` — maximum distance (blocks) between a platform lamp and a train station or docking connector, default **64**.
- Binding slot 0 validates against the village limit; slot 1 validates against the station/connector limit. Existing config files keep old keys unused; new keys are generated with default 64 on load.

### Fixed — full-value meal allowance now uses actual travelled route distance
- The distance-based meal allowance previously used the straight-line origin/destination distance. On a loop/curved railway (or two nearby stations on a long route) that gave 0 full-value portions even though the train actually travelled a long way, so every meal was reduced to the half-value ratio.
- Each occupied seat now accumulates the actual rail distance travelled while the train is moving (`SeatDistance` in the train manifest; preserved across carriage recomposition, ignored on teleport/reload jumps; legacy saves and aviation/physical structures fall back to the straight-line distance).
- The full-value portion count is computed from `max(straight-line distance, travelled route distance)`.
- Added a debug log line when transferring: `[meal] portions=… raw=… straightDistance=… routeDistance=… fullMeals=… overRatio=… paid=…`.
- Note: the test server's existing config still has `food.feedIntervalTicks = 100` (5 s feeding) and `reward.freeDistance = 0` from earlier fast-testing; the new meal math uses the actual config values. Production defaults remain 200 ticks (10 s) and 256 blocks.
