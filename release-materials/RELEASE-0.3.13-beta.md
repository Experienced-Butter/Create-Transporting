# Create: Village Transit 0.3.13-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**

## Fixed
- The lamp/redstone disembark boarding hold now truly lasts until the docking connector disconnects (no docked structure) or is removed/re-bound; transient connector states no longer clear it.
- Fixed stale `AviationDocking` `SEEN` keys after a connector state change, which could skip the next arrival settlement.
- Added `boarding hold cleared` logs for verification.

## Versioning
- Version string / jar: `0.3.13-beta`; git tag: `v0.3.13` (pure numeric).