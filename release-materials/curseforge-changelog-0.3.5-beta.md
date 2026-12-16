## 0.3.5-beta — Interaction & Dismantle Fixes

**Both client and server should update** (client HUD text, server schedule action, additional mixins).

### Fixed
- **Dispenser binding cancel feedback**: switching away from the Food Dispenser item now shows a red action-bar warning **"Placement cancelled"** while clearing the pending binding target.
- **Disembark Passengers schedule action**: when Create invokes the action in the short window where the train has no current station yet (arrival/departure), the action now waits and retries instead of being silently skipped and consumed. It runs once the train is stopped at a station; unlinked stations still do nothing and advance normally.
- **Train dismantle & packaged food**: unmounting a Create Item Vault now unseals all packaged stacks before the inventory is applied to the world vault; drops via `Block.popResource` / `popResourceFromFace` also unseal packaged stacks, so dismantling a train never produces packaged food items.
