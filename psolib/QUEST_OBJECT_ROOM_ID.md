# Obj Room ID parameters

`Obj Room ID` is DAT object type `0x000E`, named `TObjRoomId` in newserv.
It is an invisible trigger that updates the **player's current room ID**
according to proximity and the player's position relative to an oriented
divider. It does not move the player, resize a room, or reveal a minimap mesh.

## Parameter contract

Offsets are relative to the start of the DAT object record. Each field below
occupies four bytes. UI labels describe newserv's comments; they are not
original Sega member names.

| Parameter | Offset | Disk type | Editor label | Meaning |
| --- | --- | --- | --- | --- |
| `param1` | `0x28` / 40 | F32 | `Radius factor (x10)` | Formerly `SCL_TAMA`; active radius = value × 10 |
| `param2` | `0x2C` / 44 | F32 | `Front-side room` | Room selected when the position dot product is positive |
| `param3` | `0x30` / 48 | F32 | `Back-side room` | Room selected when the dot product is zero or negative |
| `param4` | `0x34` / 52 | I32 | Not exposed | No documented meaning; unused by the inspected room-update paths |
| `param5` | `0x38` / 56 | I32 | `Direction angle` | Y-axis direction, stored as a PSO angle: `0x10000` = 360° |
| `param6` | `0x3C` / 60 | I32 | `Room update mode` | Normal versus special player-room write path |

The editor displays `param5` through the existing angle control in degrees.
Room values remain floats on disk; the client converts the selected value to
an integer. Label changes do not alter raw offsets, defaults, or serialization.

## Radius and side selection

`SCL_TAMA` is the old QEdit label for `param1`. Its name plausibly combines
"scale" and Japanese "tama" (ball), but no original-author explanation was
found. That etymology is not a specification of the collision shape.

For positive values, 4 means radius 40 and 5 means radius 50 in game-coordinate
units. The inspected BB handler uses **XZ distance squared**, strictly less
than `(param1 * 10)^2`. It is not a three-dimensional sphere test. An outer
early-rejection check adds 30 units; those extra units do not enlarge the
actual room-write radius. Use positive radii when authoring; zero/negative
values are not documented here as supported disable modes.

Within range, the handler rotates `(0, 0, -1)` about Y by `param5`, then takes
the dot product with the XZ vector from the object to the player:

- Positive: choose `param2`.
- Zero or negative, including the dividing line: choose `param3`.

This depends on player **position**, not facing direction or movement history.
The old labels `Next Room` and `Previous Room` did not represent a remembered
room sequence. `param5` is independent of the object's generic Rotation Y.

## Room update mode

newserv documents `param6` as ignored on v2 and earlier. On v3 and later:

- `65536` (`0x00010000`) writes only the first player-room field and sets player
  flag `0x02000000`.
- Other values call the normal room setter, which also updates the second
  player-room field on special maps.

In the inspected BB player update loop, `0x02000000` skips one automatic
nearest-room overwrite of the first field, then is cleared. It is not a
persistent mode. newserv also describes effects on `TObjRaderCol`; the traced
update loop alone does not establish all downstream radar behavior. Do not
interpret this as a permanent minimap-disable switch or treat other values as
independent combinable flags.

## Why Forest and CCA need explicit room transitions

The player's current room ID, geometry room IDs (qedit calls these sections), and minimap room IDs are
different concepts. "Gameplay room" is only shorthand for the player's room
number used by game logic, not an original Sega field name.

Ordinary position-based room detection writes player-room field 1 (verified on Blue Burst
only; the GC nearest-room updater was not located). The normal
room getter reads field 2 instead on Forest 1/2, CCA, Jungle East/North,
Mountain, Seaside, Seaside Night, Tower, De Rol Le and Barba Ray (not Seabed,
Gal Gryphon, Olga Flow, Gol Dragon, Episode 2 VR Temple/Spaceship (areas 19-22) or,
inferred, Episode 4). The normal setter writes
field 2 on those maps and on Pioneer 2, and always writes field 1; the
`param6 = 0x10000` path writes field 1 only. The getter returns 0 on Pioneer 2.
Both fields apply to player ids only; other actors use field 1.

Sources: the GC setter `set__10TObjRoomIdFPvs`, the GC player-room getter
(misnamed `get_stat_by_key_state__13TUnk_804B9870Fv` in pso-decomp), and the
`group_selection_area_id_table` (area ids 0x17-0x1B, 0x22, 0x23) in
pso-decomp, plus the equivalent BB functions in the BB client decompilation.
The Episode 4 exclusion for BB is inferred from the GC table and function names:
the BB map-category table is not recoverable from the decompilation.

### Boss maps

The De Rol Le and Barba Ray arenas are a single room 1 (De Rol Le radius about
106; Barba Ray about 117, plus an exit corridor outside that radius). Nearest-
section detection returns -1 for a position outside the section radius. Stock
data places one `TObjRoomId` on each (radius 150 and 200, both side values
1.01), so the player stays in room 1, matching the boss and the objects. 1.01 is
Sega's stock value; the .01 has no effect because the value is truncated to 1.

The reason for that placement is an inference, not a verified fact: field 2 is
sticky and is the value synchronized to other players, so the pin gives a
deterministic room that matches the spawn room on arenas whose room-getter is
field 2.

This map-specific rule explains why a **square CCA room still needs the
appropriate transition**: the client does not choose its room-update method
from the visible shape of the walls. It also does not mean every special map
requires newly authored door triggers. Preserve the stock map's conventions.
Incorrect room assignment can affect room-dependent interactions; community
authors report visible but untargetable enemies in Forest/CCA.

The community explanation that Forest has a 4×4 spatial grid not matching its
visible rooms is useful context. It is not proof that CCA uses the same grid,
or evidence of Sega's original design rationale.

## Authoring and editor boundaries

1. Start from stock object data for the exact map and variation.
2. Place the trigger in a required doorway or passage; set both side IDs and
   the direction to match the intended rooms.
3. Cover the traversable passage with a positive radius. A small radius can
   be bypassed; an excessive one can reach unrelated paths or overlap another
   divider. Do not depend on overlapping trigger update order.
4. Cover spawn/warp arrivals. For an arrival trigger that always assigns one
   room, set both side IDs to that room.
5. Test both directions, edge paths, warp arrival, enemy targeting, and relevant
   doors/events in the client.

For example, with `param5 = 0x4000` the normal points along -X: the west side
selects `param2`, and the east side or divider selects `param3`, while in range.

When selected, the editor shows a red ring at the formal `param1 * 10` radius,
the dividing diameter perpendicular to the rotated normal, and two translucent
half-discs. Cyan marks the positive-dot front side (`param2`); purple marks the
zero-or-negative back side (`param3`). Each half displays its room number as an
integer. This display updates with the parameters and object position. It is
hidden when the object is unselected and does not simulate player update order.

## Unknown parameter and evidence limits

newserv skips `param4` in its object-specific comments. The inspected BB
update/debug paths and local GC `TObjRoomId::run_task` reconstruction do not
use it for room selection. Sylverant only supplies a generic data slot:
`map_object_t.dword[2]` at `0x34` (its array starts at `0x2C`). QEdit Wiki labels
the slot `-`. Preserve its bytes rather than inventing a meaning or clearing it.
This is not proof of universal non-use across every client version.

Sources checked on 2026-10-27:

- [newserv Map.cc](https://github.com/fuzziqersoftware/newserv/blob/master/src/Map.cc)
  (`TObjRoomId`) and [Map.hh](https://github.com/fuzziqersoftware/newserv/blob/master/src/Map.hh)
  (`ObjectSetEntry`): parameter semantics, version notes, and record layout.
  Local revision: `056b9834d4bda79cbecfc1bbdbaab07d981f8997`; upstream also checked.
- [Sylverant mapdata.h](https://github.com/Sylverant/ship_server/blob/master/src/mapdata.h):
  generic storage, not an object-specific `param4` definition.
- [QEdit Wiki Itemsname.ini](https://qedit.info/index.php?title=Itemsname.ini):
  historical labels, retrieved from indexed text; direct retrieval returned 403.
- [Matt's room-ID explanation](https://www.pioneer2.net/community/threads/qedit-help.7358/)
  and [tofuman's placement advice](https://www.pioneer2.net/community/threads/qedit-help%EF%BC%81.10865/):
  first-hand community guidance, not official Sega specifications.
- Local BB decompilation `Psobb.exe-05112026.c`:
  `SinowberillMapObjectUpdateHandler_0066f044` (`0x0066F044`),
  `SinowberillChallengePlayer_UpdateLoop_00689790` (`0x00689790`),
  `set_player_room_id`, and `get_player_room_id`. Recovered names are not
  original symbols; the "Sinowberill" name does not identify the owning enemy.
- Local GC reconstruction: `pso-decomp/src/pso/object/TObjRoomId.cpp`.

Project validation passed psolib JVM tests, the 13 selected property-controller
and selection-visualization browser tests, and the production distribution.
These checks validate the editor change, not client runtime behavior. This
alignment did not include a new in-game test or verification of every version.
