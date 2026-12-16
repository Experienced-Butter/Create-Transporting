# Create: Village Transit 0.3.4-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server should update** from 0.3.3-beta (server behaviour change only).

## Changed
- Stopped-train boarding attempts now run once every 5 seconds (100 ticks) instead of every second.
- Normal arrival boarding is unchanged (immediate); trains already parked when the world loads get their first periodic attempt after 5 seconds.
- Forced "Disembark Passengers" still suppresses periodic boarding at that station until the train departs.

## Versioning
- Version string / jar: `0.3.4-beta`; git tag: `v0.3.4` (pure numeric).