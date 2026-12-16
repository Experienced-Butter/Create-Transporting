## 0.3.3-beta — Interaction & Passenger Fixes

**Both client and server should update** (client targeting/GUI, server boarding logic, additional mixins).

### Fixed
- **Dispenser binding cancel**: switching the main hand/hotbar away from the Food Dispenser item now clears the pending binding selection (outline and connection line disappear).
- **Food Dispenser GUI with food in hand**: any non-sneaking right-click on a Food Dispenser opens the GUI regardless of the held item (including supported food); food is stored through the GUI slots. Sneak + block item still places a block above.
- **Packaged food escaping through the portable storage interface**: added unsealing safety nets on NeoForge `CombinedInvWrapper.extractItem` and Create's `ItemHandlerWrapper.extractItem`, and simulated extractions are now unsealed silently as well. Packaged food extracted through the Portable Storage Interface, chutes, funnels or other wrappers comes out as normal food.
- **Waiting travellers not boarding a parked train**: while a train is stopped at a linked active village station, waiting travellers now board free seats once per second (also covers trains parked on world load and travellers generated while the train waits). The forced "Disembark Passengers" action suppresses periodic boarding at that station until the train departs.
