## 0.3.4-beta — Boarding Interval Tweak

**Both client and server should update** (server behaviour change).

### Changed
- Stopped-train boarding attempts now run **once every 5 seconds** (100 ticks) instead of every second. The normal arrival pass still boards immediately; trains already parked on world load get their first periodic attempt 5 seconds later. Forced "Disembark Passengers" still suppresses periodic boarding at that station until the train departs.
