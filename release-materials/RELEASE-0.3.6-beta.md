# Create: Village Transit 0.3.6-beta — Release Notes

**Minecraft 1.21.1 · NeoForge 21.1+ · Create 6.0.10+ · optional: Create: Aeronautics (Sable)**
**Both client and server must update** from 0.3.5-beta.

## Changed
- Removed the flat 3-meals-per-traveller-per-trip payout cap.
- Meal portions are stored chronologically per seat; the number of full-value portions is derived from the origin-to-destination distance at full train speed: `floor(distance / (catering.fullMealSpeed * food.feedIntervalTicks / 20))` (default speed 28 blocks/s, feed interval 200 ticks → 1 full portion per 280 blocks).
- Portions beyond the allowance are paid at `catering.overAllowanceRatio` (default 0.5 = half value).
- Applied to train and aviation/physical-structure settlements; meal data survives train recomposition and legacy saves.
- Raised default caps: `reward.maxPayoutPerArrival` 50000, `reward.hourlyCapPerStation` 300000, `aeronautics.hourlyCapPerStructure` 200000. Existing configs keep old values until changed/reset.
- Vinery zero-fill code-driven drinks (`eiswein`, etc.) now count as alcohol and receive the alcohol floor.

## Dev tooling (not shipped)
- Debug addon 0.1.2: `/cvdebug fooddump [filter]` writes `logs/cvdebug-food-dump.tsv` with integration food data and assessment.

## Versioning
- Version string / jar: `0.3.6-beta`; git tag: `v0.3.6` (pure numeric).