## 0.3.6-beta — Distance-Based Meal Allowance & Payout Caps

**Both client and server must update** (config keys, manifest NBT, settlement math).

### Changed — distance-based full-value meal allowance
- Removed the flat per-traveller cap `catering.mealsPerTravellerPerTrip` (previously only the first 3 portions paid out).
- Every meal portion is now recorded chronologically per seat (`MealValues`; preserved across carriage recomposition; legacy saves fall back to one portion).
- Full-value portions = `floor(distance / (catering.fullMealSpeed * food.feedIntervalTicks / 20))`. Default `catering.fullMealSpeed = 28.0` blocks/s (Create's default unpowered train top speed) with the 200-tick feed interval gives 1 full portion per 280 blocks.
- Portions beyond that allowance are still recorded and paid at `catering.overAllowanceRatio` (default 0.5 = half value; range 0–1).
- Applied to train arrival settlement and aviation/physical-structure settlement per traveller using origin-to-destination distance; same-station returns from the forced disembark action still discard meal data without payout. Meal bonuses are still only paid on trips longer than the free distance.
- Raised default payout caps: `reward.maxPayoutPerArrival` 4000 → **50000**, `reward.hourlyCapPerStation` 6000 → **300000**, `aeronautics.hourlyCapPerStructure` 20000 → **200000**. Existing config files keep their current values; update them manually or reset those keys.
- Vinery zero-fill code-driven drinks without wine keywords (`eiswein`, `villagers_fright`, `jo_special_mixture`, `bottle_mojang_noir`, `creepers_crush`) are now detected as alcohol and receive the alcohol floor instead of scoring 0.
