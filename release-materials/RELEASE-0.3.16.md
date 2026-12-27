# Create: Village Transit 0.3.16 — Hotfix Release

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics + Sable**

## Fixed
- Decorative passenger villagers no longer stay in the world after a train carrying passengers is dismantled.
  - Each decorative NPC records its train UUID; vanished/dismantled trains discard their NPCs immediately.
  - A once-per-second orphan sweep removes tagged NPCs whose carriage/train no longer exists, cleaning up stray NPCs left by older builds once their chunk is loaded.

## Versioning
- Version string / jar: `0.3.16`; git tag: `v0.3.16` (pure numeric).