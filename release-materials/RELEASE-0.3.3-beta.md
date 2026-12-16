# Create: Village Transit 0.3.3-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server should update** from 0.3.2-beta.

## Fixes
- Switching away from the Food Dispenser item cancels a pending binding target selection.
- Right-clicking a Food Dispenser with food in hand opens its GUI (any non-sneaking right-click opens the GUI; store food through slots); sneak + block item still places a block above.
- Packaged food is unsealed through additional extraction layers: NeoForge `CombinedInvWrapper`, Create `ItemHandlerWrapper` (Portable Storage Interface), and simulated extraction previews.
- Waiting travellers now board trains stopped at a linked active village station once per second, including trains parked on world load; the "Disembark Passengers" action suppresses this until departure.

## Versioning
- Version string / jar: `0.3.3-beta`; git tag: `v0.3.3` (pure numeric).