## 0.3.14-beta — Auto-Stack Returned Containers in Vaults on Food Loading

### Added
- `FoodDispensing` now consolidates identical stackable items (empty glass bottles, bowls, buckets, Tavern empty bottles/glassware, ...) stored as separate one-per-slot stacks in Create item vaults whenever a food dispenser is about to load food:
  - train vaults (`ItemVaultMountedStorage`) — at the start of train dispensing;
  - structure vaults (`ItemVaultBlockEntity` controllers) — at the start of connector dispensing.
- Log: `[CONVERT] stack: merged N item(s) in item vaults` / `stack: merged N item(s) in structure item vaults`.
- `ContainerReturn.insertIntoVault` now merges returned containers into existing partial stacks first instead of occupying one slot each.
- Verified 0.3.13 redstone hold: `21:02:19` redstone disembark suspended boarding (`removed 7 waiting 7`), no docked boarding until `21:02:24 boarding hold cleared: connector disconnected`, then `21:02:30` re-docked and boarded 7 normally.
