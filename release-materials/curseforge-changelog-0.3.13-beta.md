## 0.3.13-beta — Disembark Hold Kept Until Connector Truly Disconnects

### Fixed
- The 0.3.12 hold could be cleared by a transient non-LOCKED connector state even though the connector still held the structure, and `AviationDocking`'s `SEEN` key included the connector state string, so a stale `pos:LOCKED` entry skipped the next arrival `handle()` after a reconnect. Logs after redstone activation showed `boarding suspended` at 20:47:14 followed by `boarding while docked: +3` at 20:47:29.
- `AviationDocking` now keys `SEEN` by lamp position only (state changes no longer leave stale entries), and clears `LampRecord.boardingSuppressedUntilUndock` only when the connector block is removed, the lamp is re-bound, or the connector has **no docked structure** anymore. Transient states while the same structure is still held keep the hold active.
- Added logs when the hold is actually cleared: `[aviation] boarding hold cleared: connector disconnected at lamp ...` / `connector removed at lamp ...`.
