# Create: Village Transit

Village stations, platform lamps and passenger transport for Create — with nameplate ownership and shared fares.

**Minecraft 1.21.1 · NeoForge · Requires Create 6.0.10+ · Create: Aeronautics optional (Adds airship support)**

---

## What this mod adds

- **Village Station** — a block placed in a village. It counts villagers, beds and workstations, and turns the village into a stop.
- **Platform Lamp** — a block placed on a platform. Link it to a village station, then to a train station (or, with Create: Aeronautics, to a docking connector).
- **Travellers** — villagers at a station develop travel needs. They wait at the platform, board a vehicle that stops there, and leave at their destination.
- **Fares** — a completed trip pays out. The vehicle's nameplate owner receives the larger share, players riding along split the rest.

Everything above works without any vehicle: stations and lamps keep producing waiting travellers on their own.

---

## Quick start

1. Place a **Village Station** in a village. The block tells you whether the village is valid (enough beds and workstations).
2. Build a platform nearby and place a **Platform Lamp** on it.
3. Right-click the lamp and link the first slot to your village station.
4. Link the second slot to a **train station**, or — with Create: Aeronautics — to a **docking connector**.
5. Send a train or park an airship at the platform. Passengers board, ride, and get off at the next linked stop.

---

## Passengers

- A seat with a passenger cannot be used by players. Right-clicking it shows who is sitting there and what they want.
- On trains, an NPC villager appears on each occupied seat.
- On physical structures (Create: Aeronautics), passengers are drawn on their seats and stay attached to the craft, including while you move it with a physics staff.
- Passengers leave when their patience runs out or when they reach a matching destination.

---

## Income and ownership

- A finished trip pays the **nameplate owner** and the **players standing on board**. The owner always gets the larger part, and is paid even when offline.
- If nobody is on board, the owner receives the whole fare — automated routes are a valid way to earn.
- Vehicles are classified automatically: one that travels close to the ground or water is treated as a car, boat or ground-effect vehicle; one that climbs high is treated as an aircraft. The two earn differently, so a road vehicle is never measured against aircraft speed.
- Repeated trips on the same route lose value over time. All numbers are configurable.

---

## Commands

| Command | Purpose |
|---|---|
| `/cvtransit status` | Village station state and waiting travellers |
| `/cvtransit links` | Every platform lamp and what it is linked to |
| `/cvtransit sable [radius]` | List nearby airships, their nameplate and occupied seats |
| `/cvtransit dock <x y z>` | Inspect a docking connector |
| `/cvtransit dockbind <lamp> <connector>` | Bind a lamp's second slot to a connector |
| `/cvtransit passengers <list|pause|resume|clear>` | Pause boarding or send passengers home without a penalty |
| `/cvtransit seatrescan` | Rebuild seat registration after changing a craft |
| `/cvtransit wallet <player>` | Check a player's balance |
| `/cvtransit payouttest <distance>` | Preview a fare payment |

---

## Requirements

| | |
|---|---|
| Minecraft | 1.21.1 |
| Loader | NeoForge |
| Required | Create 6.0.10 or newer |
| Optional | Create: Aeronautics — enables airship transport; without it the mod provides the village and train experience |
| Client | Install the mod on the client to see passengers rendered on airships |

Online-mode, offline-mode and multi-login servers (Mojang plus third-party accounts) are supported; wallets are stored per UUID and persist across restarts. Worlds and configs from 0.1.x keep working after the update.

---

## Beta

- Splitting and merging airships is implemented but has not been tested on a busy server yet.
- When reporting a problem, include log lines starting with `[aviation]`, `[split]` or `[merge]`, or the crash report file.