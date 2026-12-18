## 0.3.9-beta — Container Return Logging

No gameplay behaviour change.

### Added
- Conversion log now records returned meal containers when travellers eat: `container: <item> -> train storage` / `-> dropped at station` (and `-> structure storage` / `-> dropped at station` for physical structures). Containers are queued per seat/trip, preserved across carriage recomposition, and returned at the next station stop into train/structure storage before falling back to dropping at the station.
