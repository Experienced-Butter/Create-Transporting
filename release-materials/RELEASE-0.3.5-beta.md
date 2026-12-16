# Create: Village Transit 0.3.5-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server should update** from 0.3.4-beta.

## Fixes
- Dispenser binding cancellation now shows a red action-bar warning ("Placement cancelled") when switching away from the dispenser item.
- "Disembark Passengers" waits and retries when Create invokes it while the train has no current station yet, instead of silently skipping the action; unlinked stations remain no-ops that advance the schedule.
- Train dismantling unseals packaged food: Item Vault unmount converts packaged stacks to normal food before writing back to the world vault, and `Block.popResource`/`popResourceFromFace` drops are unsealed as well.

## Versioning
- Version string / jar: `0.3.5-beta`; git tag: `v0.3.5` (pure numeric).