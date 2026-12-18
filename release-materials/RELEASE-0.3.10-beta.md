# Create: Village Transit 0.3.10-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**

## Fixed
- Aviation structure cleanup no longer mistakes a normal Create train manifest for a vanished structure and ejects its passengers after 10 minutes. Only manifests with sub-level seats are processed; releasing a vanished structure also clears its per-seat meal data.
- 0.3.9-beta added conversion log lines for returned meal containers (`container: <item> -> train storage / structure storage / dropped at station`).

## Versioning
- Version string / jar: `0.3.10-beta`; git tag: `v0.3.10` (pure numeric).