# web

This is the main Phantasmal World web application. It consists of several tools, each in their own
package. Beside these packages there's also an application, core and externals package.

## Main Packages

### application

The application package contains the main application view that provides navigation between the
different tools. The application view lazily loads and initializes the necessary tools.

### core

Contains code that is reused throughout the web project.

### externals

External declarations for NPM dependencies.

### huntOptimizer, questEditor, viewer

One main package per tool. Each tool is encapsulated in a PwTool implementation.

## Common Structure

The main packages all follow the same structure except for the externals package.

### widgets

The widgets package contains views with minimal logic. They simply display the models their
controller provides and forward user input to their controller. Their only dependency is the DOM and
a single controller.

Keeping logic out of the views makes the UI easier to test. We don't really need to have unit tests
for the views as they don't contain complex code, just having unit tests from controller layer down
and manually smoke testing the GUI layer gives us enough confidence that everything works.

### controllers

The controllers package contains the controllers on which views depend. Usually the view-controller
relationship is one-to-one, sometimes it's many-to-one
(e.g. when a view has many subviews that work with the same data). A controller usually extracts
data from a shared store and transforms it into a format which the view can easily consume. A
controller has no knowledge of the GUI layer.

### models

The models package contains observable model objects. Models expose read-only cell properties
and allow their properties to be changed via setters which validate their inputs.

### stores

The stores package contains shared data stores. Stores ensure that data is loaded when necessary and
that the data is deduplicated. Stores also contain ephemeral shared state such as the currently
selected entity in the quest editor.

### rendering

`core/rendering/conversion` turns Ninja models (XJ/NJ) and XVR textures into three.js meshes and
textures for both the Viewer and the Quest Editor: vertex colors, material diffuse, Ninja blend
factors, opaque/transparent strip tables, back-face culling and mipmaps. What this reproduces from
PSO and what it deliberately leaves out is documented in
[docs/rendering-fidelity.md](../docs/rendering-fidelity.md).

Quest Editor rendering components consume focused capability interfaces from `QuestEditorState.kt`
instead of the concrete `QuestEditorStore`. Cross-cutting editor invariants remain atomic inside the
store without making that concrete store the rendering API. Event selection and viewport entity
selection are separate capabilities. Renderer-backed capabilities such as NPC ground placement are
scoped to one Quest Editor instance and have a single explicit lifecycle owner.
Mesh consumers depend on the `EntityMeshLoader` capability rather than the asset-cache
implementation. `EntityAssetLoader` keeps cached mesh prototypes and gives each consumer a clone
with independently disposable geometry, materials, and textures. Cloned textures are explicitly
marked for their first GPU upload because Three.js does not preserve that state when cloning;
materials that share a source texture continue sharing one owned clone. Failed prototype loads are
evicted so transient asset errors can be retried instead of caching a fallback mesh.

`QuestMeshManager` is the rendering composition root. It owns one manager each for labels, selection
visualizations, Challenge previews, and NPC grounding; `EntityMeshManager` is limited to instanced
entity meshes and their per-instance indicators. Selection helpers consume the same visible-object
list as object meshes, and NPC grounding is invalidated whenever collision geometry changes. Each
manager removes its owned scene nodes and disposes their resources when its lifecycle ends.

`EntityMeshManager` places each entity in the instanced mesh for its render key: entity type, object
model, Ultimate skin, and texture variant. A texture variant is an object parameter that selects one
of the textures bundled in the object's XVM, following newserv's Map.cc: the Forest Door digit, the
blue or red warp lines (param6 of floor, quest, ending and EP2 warps), and the laser fence colors
(param1 of laser fences, param6 of their switch, param5 of the Ruins 4x2 fence and fence switch).
Editing the parameter moves the entity to the matching mesh. The Entity panel edits warp and fence
colors with a select box using newserv's color names; an out-of-range value shows the color the
client renders (any nonzero warp param6 is red, fence colors clamp to red..magenta). The Forest
door key switch keeps a numeric field because its param6 selects one of ten unnamed colors. The key
is re-read after the asynchronous mesh load, so a model change during the load cannot leave the
entity in a stale mesh. Instanced meshes have a fixed capacity; an entity that doesn't fit is logged
and skipped, and is added again once a render-key change selects another mesh. Disposing an instance
container also disposes its instances.

For object models whose client draw uses motion 0 from the same archive, the asset loader reads
the paired `.njm` beside the model and bakes the client's initial frame into the shared instanced
mesh. The scene and object palette therefore use the same pose. The current verified pairs are
types 898, 400, 524, 525, 530, 529, and the second model part of 522 and 700. The pose uses the
Viewer's NJM parser and animation tracks; an animated position, rotation, or scale channel replaces
the node's corresponding bind channel.

Challenge seed previews use each DAT room table's declared location count. The original client's
32-location implementation limit is not a file-format limit: patched Ephinea quests such as the AO
series can contain larger tables, which remain editable, serializable, and seed-materializable.
The same extended format uses the high byte of the Event2 wave field as metadata, while the low byte
remains the materialization wave limit. Event2 entries that generate zero enemies are control events
and do not require a random-location room table.

DAT field names in the editor follow newserv: an object's `group` (+0x0A, labelled "Group"), the
DAT room of objects, enemies and events (+0x0C / +0x08, labelled "Room"; newserv, pso-decomp and the
original BB/GC class names such as `TObjRoomId` and `TCheckRoomSequence` say room, while qedit and
community decompilations call the same field "section"; it is unrelated to the player's Section ID
colour) and an enemy's or event's
`wave_number` (labelled "Wave number"). Event actions are `construct_objects(room, group)` (0x08,
qedit "spawn NPCs"), `set_switch_flag` / `clear_switch_flag` (0x0A / 0x0B, qedit "unlock/lock
door"), `trigger_event` (0x0C), and the read-only "No-op" (0x00), "Construct enemies" (0x09) and
"Construct enemies (last action)" (0x0D, `construct_enemies_stop`), which the editor shows but
keeps unchanged. Unknown action codes are shown as "Unknown action (n bytes)" and kept as raw
bytes. The client stops at 0x0D and at unknown actions, so "Add action" inserts new actions in
front of a trailing one of those, and saving moves any such action to the end of its list.

An unedited DAT is saved byte-for-byte (below, "section" means a DAT file segment, not a room): `DatFile.layout` remembers section order, empty sections
and bytes after the terminator, and each event keeps its original action stream area, so event
order, shared stream offsets, padding, `flags` and `event_type` come back unchanged. As soon as an
event or its actions are edited, deleted or added on a floor, that floor's action streams are
rewritten compactly (any gap between the entry table and the action streams and the original
padding are dropped then; the section's 4 format bytes and every byte after a 0x0D action are
kept, except that padding bytes (0xFF, 0x00 in challenge mode) at the very end of the last stream
are cut off after a 0x0D or unknown action, and the writer re-aligns the area to 4 bytes with
them, so repeated edit + save cycles keep the file size constant). Known exceptions where an unedited DAT is not saved
byte-for-byte:

- The challenge-mode random-location room table is always written sorted by room ID (the BB client
  binary-searches it), so a DAT whose table is unsorted changes.
- Several sections with the same type and floor are merged into one section on that floor (the
  writer groups entities and events by floor), and the extra section is dropped. Merged event
  sections are also written compactly.
- An event section whose action stream offset points inside its own entry table keeps only its
  format bytes; the overlapping layout cannot be reproduced.
- Bytes at the end of an objects or NPC section that do not make up a whole entity are dropped
  (the parser only logs a warning).
- A negative event count in an event section header is read as 0 events. Such a section is
  restored verbatim as long as no other section on the same floor has events (otherwise it is
  merged away, see above).

An unedited BIN is saved byte-for-byte in the same format: `BinFile.layout` / `Quest.binLayout` keeps
the original header (unknown bytes such as `unknown_a3` and the +12 field, text padding after the
terminator, shop padding), and the original body (bytecode, label table, any trailing bytes and a
size field that does not match the file). The body is only reused while the bytecode IR still writes
exactly what the unedited IR wrote at load time; any bytecode edit writes the canonical body (labels
only for existing segments, no trailing bytes, matching size field). Edited header values (id,
language, name, descriptions, shop items) are written canonically while the other header bytes are
kept. The 920-byte header in a BB (`BB_V4`) QST is the short BBBase header used by some
quest editors. It contains UTF-16 name and descriptions at the same offsets as the full BB
header, but has no extended shop table. The QST version disambiguates it from a padded PC
header. An unedited short BB BIN keeps its original 920-byte header and body.

QST loading supports online and download quests for DC, PC, GC, and Xbox. Script version
autodetection prefers the QST container version only when candidate parse scores tie; a better
score always wins. Loose BIN/DAT files retain their normal candidate order. Download BIN/DAT
payloads carry a little-endian decompressed length and seed followed by V2-encrypted PRS data;
the loader decrypts and checks that length before parsing. Xbox QSTs use 84-byte open-file
headers and V3 little-endian BIN/DAT data. Saving a loaded QST to the same container version
preserves its download or online container, download seeds, and Xbox header fields. Xbox quests use
the GC_V3 script and BIN/DAT version in the editor; their Xbox container identity is retained
separately for QST saving.

Saving ASM text edits re-assembles the bytecode. Disassembling and re-assembling an unedited
script writes the same bytecode. Details that make the round trip exact: an `arg_pushr` into a
register parameter (the value of the register is the register number; the client's
`opcode_arg_pushr` pushes `registers[n]`, `opcode_arg_pushb` the literal) is written `@r5`, and a
plain register is `r5`; trailing NULs of a string segment are written `\0` (the first one is the
terminator) and fix the segment size, a string without them keeps the usual 4 byte alignment; floats
that don't survive a decimal round trip are written `f32_0x7fc00001`; `leta` is 0x0a on V0_V2 and
0x0c on V3_V4.

String escapes changed with this: `\\`, `\"`, `\n`, `\r`, `\t` and `\0` are now recognised in string
literals. An older script with a literal backslash followed by one of those characters (for example
`"C:\temp"`, which used to keep the two characters) now reads as the control character, and `\\`
reads as one backslash; a backslash followed by anything else is kept as written.

A GC/DC quest with header language 0 is read as Shift-JIS (language 0 is Japanese), but translated
French, Spanish and German quests carry language 0 with Latin-1 text. This is a heuristic that
runs once per loaded quest (for the version that wins the autodetect): the texts are the header
name/descriptions and every bytecode string, and the Latin-1 reading is used only when (1) it
writes the original bytecode back, (2) it has at least one Latin-1 letter (U+00C0-U+00FF excluding
× U+00D7 and ÷ U+00F7) next to an ASCII letter (not counting one directly followed by
`@ [ \ ] ^ _ ` { | } ~`, which are
Shift-JIS trail bytes), (3) there are more than three times as many of those as kana, CJK punctuation,
full-width characters and half-width katakana in runs of at least two in the Shift-JIS reading
(isolated half-width katakana are not counted; real Japanese text has many; Latin-1
text read as Shift-JIS produces at most a few kanji, and kanji are not counted because accent plus
letter pairs read as kanji too), and (4) there are more than twice as many of them as C1 control
characters (U+0080-U+009F) in the Latin-1 reading (Japanese lead bytes decode to those; translated
quests keep a few from Shift-JIS punctuation embedded in Western text). This also catches Latin-1
text whose accents happen to form valid Shift-JIS pairs and so round-trips as Shift-JIS. Limits: a
Latin-1 quest without any accented letter next to an ASCII letter keeps the Shift-JIS reading
(accents then show as kanji and newly typed accents save as `?`; unedited bytes stay exact either
way), and a Japanese text of only kanji next to ASCII letters whose trail bytes are all ASCII letters
cannot be told from Western text.

The editor keeps these guarantees: loading a quest and re-assigning entities to rooms never rewrites
an angle whose stored value already produces the same rotation (out-of-range and float-bit-pattern
angles keep their bytes), dragging an entity within its room leaves its rotation bytes untouched, and
the count-down timer's angle fields are parameters, not a rotation. Moving an entity to another room
keeps its world rotation: when the new room's rotation equals the old one the re-derived rotation is
the stored one and its bytes are kept, otherwise the rotation is re-derived from the world transform
and those bytes change. The optional
editor-layer corpus test (see the root README) checks the load/save path against a local library.

Dock layouts use GoldenLayout 1.5.9 with popouts disabled. `DockWidget` suppresses that version's
legacy window `unload`/`beforeunload` binding before initialization; widget size cells and explicit
disposal remain the owners of resize and teardown behavior.

## Document and loading ownership

Every quest save synchronously commits valid script text before serializing. Assembly diagnostics
with errors block the write; the analyser's partial IR is never treated as a savable script.
All output buffers are prepared before asynchronous file access begins. A successful write marks
only the captured document revision saved, so edits made during the write remain dirty. Replacing
the document invalidates callbacks for its old save and pending assembly.

Hexadecimal and Hide NOP display changes retain the same Monaco model and undo history. Their
history entries share the underlying document revision; initial and reformatted revisions retain
their original IR so undoing a hidden-NOP edit restores the original instructions. The main command
stack uses unique revision identities so a new branch cannot reuse a discarded save point.

Lobby DAT and Free Roam saves validate the portions of the quest that their output files cannot
store against the loaded baseline. Unsupported edits block saving and remain dirty. Empty object,
NPC, and event outputs overwrite existing files to persist deletions; absent output targets are
never interpreted as filenames.

Every quest saves in its own version. A `.qst` or `.bin`/`.dat` keeps the version it was loaded
with; a Free Roam folder saves in the version of its data (a DC/GC bin header — 468 bytes — or
V3-style `map_<area>_NN_NNd.dat` names mean GC v3, otherwise Blue Burst), and Save As hides the
version selector for Free Roam so BB and V3 files are never mixed in one folder. V3 `ad.dat` files
are an alternate 68-byte object list, not NPC data, and are neither loaded as NPCs nor rewritten.
New quests, city maps, and lobbies default to Blue Burst.

Version also decides rare-variant rules: Rappy rarity is `param6 & 1` on BB and `param6 != 0`
elsewhere; a Pouilly Slime is forced by DAT `param7` bit 0 on DC/PC/GC, while BB ignores the map
fields (the server rolls rarity), so the BB entity palette does not offer Pouilly Slime.

The NPC palette lists only the types the client can construct in the current area. The Episode I
battle maps BA Spaceship and BA Palace share one enemy table (pso-decomp `EnemyFactoryTables.cpp`):
Hildebear/Hildeblue, Grass Assassin, Evil/Pal/Guil Shark, Sinow Beat/Gold, Delsaber, Chaos Bringer
and NPC Enemy (0x33), with no town NPCs or bosses. An NPC Enemy's subtype selects the monster from
the per-map NPC51 table in `StageNpcMapping.kt`.

The object palette offers Battery, Floating Soul, and Butterfly only for DC v1/v2 and PC v2
quests. It offers GBA Station only for GC v3 quests, in Episode I Pioneer II and Episode II Lab.
Objects already present in a quest remain selectable and editable on every version.

Logic objects use camera-facing, roughly 20-world-unit solid 3D symbols as their scene pick targets
and palette markers. Each symbol starts above its object and keeps its world size
as the map zooms. An invisible box covers its fixed bounds for raycast picking. Symbols turn
partially toward the camera's pitch, with a fixed −0.45-radian yaw offset. Their geometry and
materials are shared across instances; no canvas icon texture is used. Palette thumbnails use
the same geometry, yaw, and a fixed 30° reference camera. The Camera and Sea Lily native-model
thumbnails isolate their largest spatial triangle cluster from the asset's scattered copies;
the placed objects still render every part. Event Collision uses a solid muted
yellow lightning bolt with the same dark outline as its peers. Script Collision and Quest Collision 2
use blue code brackets for walk-in activation; Interactive Script Collision adds a button for activation by a press.
Obj Room ID uses a cyan door; sound, light, hazard, radar, chat, timing, plate, and collision objects
use corresponding
map-legend symbols. City Service Trigger uses a service counter with a person, Trade Range opposite arrows,
Lobby Warp Menu Trigger a list, and Insta-Warp a curved arrow.
Ground Item Sensor uses a box, Targetable a crosshair, Effect sparkles, Image Board a picture,
Radar Icon a pin, Firework a burst, Lightning Controller a cloud and bolt, Live Camera a camera,
and Temple Map Detect a folded map. Poison Fog uses a cloud except in its floor-13 Boss Warp
role, where it uses the warp arrow. Quicksand, Push Zone, and Fireball Launcher have named symbols. Unverified logic types use a grey solid question mark.
When the quest BIN supplies a valid `call_image_data` XVR picture, placed Image Boards show
that picture on their two-sided, scaled and rotated quad. A quest without that call uses its
only valid PRS-compressed XVR data segment. Otherwise the Picture symbol remains as a
placeholder. Palette thumbnails always use the Picture symbol.
Legacy range rings appear only while selected, in bright red with the editor's existing radius
formulas; Script Collision's ring is thicker. ObjRoomID shows a selected-only cyan formal-radius
ring and dividing diameter, teal-green front and purple back translucent halves, and their room numbers;
its palette thumbnail shows the door symbol. No pre-check circle is shown. Other trigger shapes appear only when selected.
Palette thumbnails show only the identifying symbol. Selected map objects show trigger shapes
using the object's DAT parameters. Shape kinds are an XZ circle
(vertical cylinder with unrestricted Y), a sphere, a rotated box, four wall sides, or a quad.
Both circles and spheres have one horizontal circular outline in their shape family colour. Non-fog
spheres draw only that circle at the object position in the scene, with no fill. Fog
Collision, Fog Collision SW, Poison Fog outside floor 13, and Heat keep a translucent sphere and
outline when selected. The Sphere shape kind remains distinct in quest data.
Secondary ranges use a dimmer outline. An anchor alone means no spatial range or no proven
boundary at that object's DAT position; it does not imply a zero-sized trigger.

Selected spatial shape outlines retain their separate, muted palette.

| Selected-range family | Colour | Typical objects |
| --- | --- | --- |
| Trigger, script, event, switch, chat, menu, service | `#7293AC` | Touch Plate |
| Sound and BGM | `#6FA87C` | Env Sound, BGM Collision |
| Light, visual effect, screen effect | `#C9A253` | Actor Light, Image Board |
| Fog, heat, poison, ground hazard | `#9B7FC2` | Fog Collision, Heat |
| Collision, wall, door bounds | `#9A9EA3` | Chara Collision, Map Collision |
| Radar, HUD, camera | `#5FAFAF` | Radar Collision, Live Camera |
| Warp logic without a model | `#6C8FD8` | Insta-Warp, Boss Warp on floor 13 |
| Unknown or unverified | `#8C8C8C` | Unknown Item 16 |

Viewer geometry, textures, and animations have independent request revisions. Results and failures
may update only the outputs their request still owns; disposal invalidates all pending work.
Local imports also check the content revision so newer selections or imports supersede older file
reads. A texture-only replacement can coexist with an in-flight geometry request.

Regression suites cover these boundaries in `AsmDocumentTests`, `UndoStackTests`,
`QuestSaveCoverageTests`, `FreeRoamSaveTests`, `AsmFloorMappingTests`, and `ViewerLoadingTests`.
Save tests use controlled file-system handles and parse the resulting bytes; loader tests control
completion order and failures. Native file-picker permissions and actual WebGL pixel output still
require separate integration checks.

## Subprojects

### web:assembly-worker

Does analysis of the script assembly code and runs in a worker thread.

The worker batches client messages and reports analysis results as notifications. `SetAsm`,
`UpdateAsm`, and `UpdateUsedFloorIds` carry an incrementing generation that the worker echoes in
every notification; the client drops notifications that do not match its current script or
DAT-context generation. Text and context changes are processed in the same queue. A new generation
republishes current outputs even when their values are unchanged, because the client may have
discarded the previous generation's notification.

Script assembly/disassembly and floor-map derivation use the loaded quest's `version` dialect,
used DAT floors, and active DAT script entry floors (`datEntryFloorIds`). Floor-mapping updates
are emitted only when assembly has no errors and include the resolved `scriptEpisode`. Entity/event
collection changes update the floor context without replacing script text or undo history. Only
script-owned map layouts accept worker mapping updates; Lobby and Free Roam retain the layout
explicitly selected by their loader.

## Quest Editor Floor Map Variation Editing

For script-backed quests (`floorMappingsFromScript = true`), the toolbar Floor dropdown
(`FloorSelectWidget`) renders each multi-variant non-boss, non-lobby floor as a split row:

- Clicking the row navigates to that floor without modifying the script.
- Hovering, clicking, or pressing `ArrowRight` on the trailing `[ Map N ▸ ]` badge opens a
  cascading `Map 1..N` submenu that edits the script through `FloorDesignationEditor` as the single
  source of truth and synchronizes the 3D viewport, rooms, entities, and toolbar immediately.
- Floors that cannot be safely auto-edited (Hide NOPs active, assembly errors, conditional branch
  ambiguity, dynamic/unreachable designations, `type` 1 or 3, aliased `0:`, or no free scratch
  registers) display a `[ 🔒 ↗ ]` button with a tooltip that activates the Script tab and jumps to
  the relevant line.

`FloorDesignationEditor` supports all quest versions:

- **Blue Burst (V4)**: edits `bb_map_designate` in place (supporting both 4-arg legacy and 5-arg
  forms, preserving hex/decimal formatting) or inserts `bb_map_designate` into `0:`.
- **DC V2 / PC V2 / GC V3** and **DC NTE / DC V1**: edits existing `map_designate_ex` /
  `map_designate` designations in place (`leti`/`letb`/`letw` or `clear`/`set` -> `leti`) when the
  variation register is dead after the call, wraps with `leti` before/after when shared with later
  instructions, and allocates unused scratch registers in `0:` for unmapped default floors.

Every programmatic script edit is pre-validated (full reassembly, reachability, target mapping,
and invariance of all other floors) before mutating the Monaco model. Undo/redo stays single-owner
on Monaco's `TextModelUndo` (with a model-level `undo()`/`redo()` fallback when the Script tab is
unmounted) and tracks lossy NOP-stripped revisions per document version. Out-of-catalog variants
are preserved in the dropdown with `(unsupported)` and omitted from 3D geometry and 2D map export
instead of substituting Map 1. Regression coverage lives in `FloorDesignationEditorTests` and
`QuestEditorToolbarControllerTests`.

### web:assets-generation

This code is manually run to generate various assets used by web such as item lists, drop tables,
quest lists, etc.

Run `./gradlew :web:generateAssets` to generate these assets and copy them into
`src/jsMain/resources/assets`, the resources directory consumed by the web build.

NPC models can be extracted from a PSO BB installation with:

```shell
./gradlew :web:assets-generation:extractNpcModels \
  --args="<pso-data-dir> web/src/jsMain/resources/assets/npcs"
```

The extraction includes post-processing for the Episode I Sinows. The normal texture bank contains
the original Gold and Beat textures, while the Ultimate bank contains the original Red and Blue
textures. The rare textures are remapped to the slots referenced by the shared model without color
conversion or texture re-encoding. All four variants use the retracted-blade bind pose by default.

Dubchic and Gilchic share the `me2` model. `bm_ene_dubchik.bml` entry 0 carries Dubchic's texture
and entry 1 a rusted variant; Gilchic's texture is the standalone `me2_y_me2_z.xvm`. The Ultimate
files follow the same layout: Dubchich (yellow) is `bm_ene_dubchik_a.bml` entry 0, and Gilchich
(white and pink) is that model with the standalone `me2_y_me2_z_a.xvm`.

## Model Viewer Assets

The viewer weapon catalog is generated from ItemPMT and Unitxt. Separate items can share a geometry
model and select a different texture from ItemPMT. For example, Agito (1975, 1977, 1980, 1983,
1991, and 2001) uses model 15 and texture 271 for every year. Orotiagito shares model 15 but uses
texture 15.

The Mag and shield catalog uses 143 distinct model/texture pairs from the BB V4 Ephinea ItemPMT
and Unitxt for the bundled Ep4 archives. A model can appear with several textures, such as Genpei.

Viewer URLs always contain the selected `model` when one is selected. The `section_id` and `body`
parameters apply only to character models and are removed from NPC and item model URLs.

Item model archives can contain more than one XJ or NJ root. The viewer preserves the original
behavior of rendering only the first root unless a model has a verified multi-component catalog
presentation. Model 54 (`Wok of Akiko's Shop`) combines the wok and ladle and enables UV-less
texture environment mapping. Varaha, Garuda, Angel's Wing, Devil's Wing and Elenor each retain
both client-confirmed geometry roots in the static preview. Mag animation, runtime placement and
coloring are outside this preview. Record the client evidence for an additional multipart model
before changing its assembly.

For lobby objects the Viewer exposes verified model variants and shows the wedding
arch's two static parts. The Editor also applies the selected lobby event and the
pigeon's DAT parameters. The butterfly uses two original model/texture pairs.
Pigeon, curtain, wedding arch and tree use the original shared lobby XVM.

LittleCryotube has four verified models. Seabed Lower uses a separate pack in the
Editor. The Viewer shows the standard pack, which the Editor also uses for the Tower.
Original source and static preview limits are recorded in the
[asset completeness ledger](../docs/asset-completeness-review-ledger.md).

Weapon catalog rotations and multi-item layouts are likewise explicit model-index presentation
rules. When adjusting a named weapon, retain the established defaults for every unverified model
and add regression coverage for both the named model and an unaffected neighboring/default model.

## Quest Particle Previews

Quest-created particle previews use the native dimensions and per-frame scale curve stored in the
game's particle effect data. Small effects are not enlarged solely to make them easier to inspect in
the full-map editor view.

## Quest Fog Boundaries

View > Fog Boundaries draws the fog triggers of the current floor as defined in newserv's object
table (`src/Map.cc`):

- `0x0007` TObjFogCollision: param1 radius, param4 fog entry number, param5 transition (1 =
  instant).
- `0x0018` TObjFogCollisionSwitch: as `0x0007`, plus param3 (1 or more: fog is on while the switch
  flag is on, otherwise while it is off) and param6 switch flag.
- `0x0160` Poison Fog (TObjFogCollisionPoison): as `0x0018`, plus param2 poison power. On the
  Episode I Vol Opt floor it is Boss Warp (TObjWarpBoss03), with no fog parameters and a fixed
  XZ range of 20; the warp itself is not drawn.
- `0x0391` Heat: same parameters as `0x0160`.

A fog entry number lower than the current fog number does nothing; a number of `0x1000` or more is
compared as is and then has `0x1000` subtracted, so it can override a later fog. Labels show both
forms. Boundaries and their labels use the entry's colour from `fogentry.dat` (the client's table,
identical to newserv's JP BB resource) and are sized in world units, so they zoom with the map.
Overlapping triggers with the same label are labelled once, and triggers stacked at one spot that
differ only in their switch flag are drawn once with all their flags listed.

Selecting a fog trigger previews its entry as scene fog: linear distance fog from the entry's start
to its end distance with the clear colour set to the fog colour. The preview does not animate
pulsing (type 2) entries or apply a floor's default fog, which newserv does not document. Three.js
blends fog with a smoothstep curve rather than D3D's linear ramp.

## Quest Walkthrough Routes

The Quest Editor 3D view draws the walkthrough of one selected player (Red, Green, Yellow and Blue
map to client IDs 0 through 3); it is derived from quest data, not authored Guide content. Planning
has two layers.

**Journey** (`psolib/.../fileFormats/quest/walkthrough/QuestJourney.kt`, no geometry). The floors
a client plays, in order. A floor with Player Sets for other clients but none for this one is not
part of its journey and shows no route; this is how quests split players 2/2 or 1/1/1/1. Floors
without any Player Set are played by everyone. Floors connect through floor exit objects
(teleporters, Quest Warps, boss teleporters), the Pioneer 2 Ragol warp enabled by a reachable
`set_mainwarp` (matched to the client map a floor is designated with, otherwise converted to an
episode area), and client-scoped `go_floor`. The journey starts on the script's `initial_floor`
(or Pioneer 2), moves to the nearest unvisited floor by hops while leaving dead ends for last, and
returns to Pioneer 2 when Pioneer 2 is part of the client's data. Equally near floors are ordered
by the complete journey they start (fewest floor transitions, including the return to Pioneer 2),
so in Penumbral Surge #6 the tower whose top sends players on to the other tower is played first. A Ragol warp to the end of a
chain lands on the chain's head only when that head is the target's single otherwise-unreachable
predecessor.

Floors still unreached are then tried with `go_floor`/`set_mainwarp` found elsewhere in the
script, such as threads that wait for an event before opening a floor ("entered through a script
the analysis cannot trace"; their position relative to other floors is a guess), and finally with
the Ragol warp destinations that game progress opens (the first floor of each region, unless the
quest runs `clear_mainwarp` on it). A floor whose entrance the journey passed but could not return
to is reported as an alternative branch (e.g. a menu choice between courses).

A client normally arrives at its Player Set with Arrival type 0 when advancing from the previous
floor and type 1 when returning from a later floor. A Quest Warp's target arrival type selects a
matching Player Set only when its value is at least 2. The editor matches the rounded Player Set
slot to the client ID 0–3 and compares the full 32-bit arrival type, following the client behavior.
When the matching type is absent, the journey may infer another landing point and reports that
inference; the client does not guarantee it. On a floor without Player Sets the editor infers an
arrival at the exit back to the previous floor. Telepipe return positions saved by the client are
not represented by this floor graph. Challenge quests visit their floors in ascending order.

**Floor route** (`WalkthroughRoutePlanner`, walkable collision of the visible floor). Each visit
to a visible floor is planned from its arrival to the exit leading to the journey's next floor;
the final Pioneer 2 visit draws nothing because the quest is reported at the Hunter's Guild
counter, outside quest data. Among usable exits, the one next to the client's Arrival type 1 Player
Set (within 100 units) is preferred, otherwise the farthest. Interactions whose script enables the
Ragol warp to the next floor are visited before the Ragol teleporter. When a visit's exit cannot be
reached or placed (an untraced script `go_floor`, a Ragol warp without a teleporter object, exits
unreachable from the arrival), the route stops after the required objectives and reports "no
reachable exit" instead of guessing an endpoint; only final and order-unknown visits fall back to
the farthest objective.

Doors and laser fences block the route until their switch flags are on, following newserv's
`Map.cc`: a negative flag (or 0x100) is always open, a flag above 0x100 is always locked, and
multi-switch doors need every flag of their range (Caves/Mines doors store 4 minus the count,
CCA/Seabed/Temple/Spaceship doors the count). A flag is turned on by a DAT event chain that unlocks
it (from an Event Collision or an enemy box), by a script reachable from an interaction
(`unlock_door2`, `switch_on`, `sw_send`, or a `setevt` whose event unlocks it), or by a switch
object a player uses: Forest switches, laser fence switches, generic switches, Caves/Mines/Ruins
floor buttons, Ruins switches, invisible touch plates, item-detecting switches, sensors and
attackable collisions. Flags the start script turns on (floor handlers and the threads they start)
need nothing. `masterkey_on`/`masterkey_off` never open doors: the first locks every door and the
second only removes that override. A path is blocked when it crosses a closed door or fence across
its width, at its height (paths that only clip a fence's end, such as a square fence's corner, walk
around it); doors whose collision splits the walkable ground are crossed between their two sides.
Waypoints on both sides of every doorway let a route go around a closed door or fence through
another doorway. Laser fences string their lasers along their local Z axis and are crossed along local X;
doors are the other way round.

Several Event Collisions of one event, or switches of one flag, are alternatives: reaching one of
them is enough. A collision trigger (Event Collision, script collision) fires anywhere within its
radius, so a trigger whose radius reaches past a door or fence also gets a stand-in node on the
far side, and one whose center isn't on walkable ground gets stand-ins inside its radius.

The objectives that open a door or fence are visited before the exit, like interactions which
enable the Ragol warp; warp-gated floors (reachable bytecode disables and later enables map warps)
also visit their reachable DAT event collisions. Candidate order keeps all remaining objectives and
the terminal exit reachable, so one-way same-floor warps are not taken too early. A door or fence
whose flag nothing known turns on is reported ("needs switch flag N, which nothing on this floor
sets") and stays closed, unless it is the only way to the floor's exit: then the quest must open it
in a way the planner doesn't model, and the route passes it with a diagnostic.

Paths are computed on walkable collision triangles; walls and steep collision faces are excluded
before navigation connectivity is built. Every object that exposes an intra-map destination,
including ordinary, site-to-site, forced, Insta-Warp and Lab/city map warps, provides a directed,
non-rendered transition between otherwise disconnected walkable regions; so does an interaction
whose script moves the client with `p_setpos`/`p_move` to resolvable coordinates. These jumps are
drawn as dashed arcs from the warp to where it lands. Objects that stand just past the edge of the
walkable ground (e.g. Insta-Warp pads at the end of each Control Tower floor) snap to the nearest
walkable point within 8 units. A point counts as walkable only when a navigation polygon contains it:
three-pathfinding's group lookup falls back to the nearest polygon within 50 units, and its path
search excludes points on a polygon's far edges. Where neighbouring collision pieces meet without
sharing vertices (T-junctions, or vertices a hair apart on either side of the vertex-merge
rounding), seams join them; where two surfaces are stacked a little apart (a switch's base on the
floor), paths try each surface within 2 units of the nearest one. No room IDs,
event anchors, door counts, or straight-line guesses manufacture connectivity. Rendered route
ribbons follow navigation corners and repeatedly sample the local collision surface, keeping a
small clearance above uneven or vertically stacked ground.

Limits: physical reachability is only known for the visible floor, so floor-level forks take the
nearest unvisited floor; stacked same-floor warps with runtime-selected destinations are all
treated as usable; and quests without `set_mainwarp` start on their lowest Ragol floor. The script
analysis merges constant registers at join points and stops re-exploring callees in new call
contexts beyond a state budget, so large scripts stay bounded.

The Route selector is off by default, and route-only quest analysis and collision pathfinding remain
inactive in that state. Changing the selection replans the selected client's journey without
changing the editor's entity selection.
Direct client/floor dispatch is pruned for that route, while unresolved runtime branches remain
conservative. Route meshes live in `QuestRenderContext.helpers`, do not participate in picking, and
own their geometry/material lifecycle in `WalkthroughRouteRenderer`.

Logical floors, map areas, and variants are published as one editor-state transaction. Area geometry
loads asynchronously: the previous collision/render pair is cleared immediately, canceled loads
cannot publish stale or partial geometry, and a route is planned only after the matching collision
object and its bounding box are both ready. When route display is enabled, any relevant edit clears
the old route and restarts a fixed 500 ms delay. The route and its cached collision pathfinder are
computed once after inputs remain unchanged for that delay; continuous edits do not trigger live
replanning. Planning cooperatively yields between floors, all-pairs pathfinding chunks, and longer
shortest-path scans so newer input can cancel an in-flight calculation. Entity room readiness
without a position change must not trigger another plan.

## Quest Editor Object Visual Classes

`ObjectMarkerSpec` selects the same visual source for the scene and Objects palette. Visible
objects use their extracted client models and textures, including GC GJ/GVM and NJ/GVM resources.
Particle, Ep. II Particle, Ep. IV Light Source, and Item Light use the particle table and texture
atlas in the scene. Their palette thumbnails use verified effect `0x1CA` over the palette background.
Other non-static object types, including invisible logic and unresolved types, use the shared
solid symbols described above. Generic or unresolved NPCs use the original red cylinder.
Valid Stage NPCs retain their resolved opaque monster models.

The NJ converter combines weighted vertex contributions at each polygon draw. GJ strips without
authored normals keep their native winding. Palette cameras frame the converted geometry around
its bounding center. Some native assets contain many small parts spread across a large area, so
their full-model thumbnails can still appear sparse at 100 × 100 pixels.

Legacy range objects show a faint ground ring when their room and section are visible; selection or
hover adds translucent fill. Other trigger shapes appear when selected. The helper geometry cannot be picked. `Obj Room ID`
shows its room divider and two room numbers only while selected. At direction `0x4000`, its front side points toward -X. The object markers use original PSO assets.
Return Telepipe places the slot-coloured Player Set figure over the textured ring from the
original Teleporter asset. Its figure is a non-pickable helper; the ring is the pick target.
EP4 Test Door uses `objects/910.nj` and `910.xvm`, extracted from the BB
`bm_obj_ep4_door.bml` model and texture entry with the repository's BML/PRS/Ninja parsers.

Player Sets use a shared, untextured HUmar body and head mesh in the relaxed bind pose used by
script NPCs. Hair and accessories are omitted, and one Lambert material gives the whole figure
its slot color with lighting. HUmar has a plain human outline; casts have mechanical details and
other player classes have more distinctive costume silhouettes. The figure is a marker, not an NPC.
The client rounds the float at offset 40 before comparing it with client IDs 0–3; stock values such
as 1.0000002, 2.0000005, and 3.0000007 identify players 2, 3, and 4.

Player Set marker legend:

| Part | Meaning | Color |
| --- | --- | --- |
| Figure | P1 / P2 / P3 / P4 | Red `#FF4040` / green `#40FF40` / yellow `#FFFF40` / blue `#4080FF` |
| Figure | Invalid or non-finite slot | Gray `#999999` |
| Ground arrow | Forward arrival (type 0) | Cyan `#00E5FF` |
| Ground arrow | Return arrival (type 1) | Orange `#FF8C00` (complement of Forward) |
| Ground arrow | Quest-warp arrival (type 2–65535) | White `#FFFFFF` |
| Ground arrow | Negative or above 65535 (invalid) | Dark gray `#555555` |

Arrival type 65536 was copied from DC prototype data into two default quest templates; the client
never matches it, so the templates now use type 0 like the released Pioneer II maps.

The short ground arrow points in the entity's facing direction. Figure and arrow colors, position,
and facing update with property edits and undo/redo. The property panel shows the numeric arrival
type; the 3D view has no overhead text. If the character asset fails to load, the editor logs a
warning and uses the reserved editor marker.

The untextured bind-pose figure is a prototype marker and may show visible mesh artifacts.

Object IDs, names, and visual semantics follow newserv's `Map.cc` definitions as the authoritative
cross-version reference; qedit labels are reference material only. In particular, `0x0180` is the
Lobby Warp Menu Trigger, `0x0212` is Seagull, `0x0213` is Jungle Design, and `0x02BA` is Quest
Collision 2.

The 75 object types that do not load a static model are distributed as follows. These
counts describe object types, not the number or spatial distribution of instances on a particular
quest floor.

| Visual class | Object types | Meaning | Representative objects |
| --- | ---: | --- | --- |
| `EditorMarker` | 1 | Editor-only position marker | Player Set |
| `InvisibleLogic` | 39 | Non-rendered triggers, collisions, controllers, and forced transitions | Event Collision, Quest Collision 2, EP4 push, game-flag and HP-drain zones |
| `RuntimeVisual` | 21 | Client- or map-specific visuals without a standalone editor object model | Particle, Lens Flare, Seagull, Barba Ray Teleporter |
| `OutsideBlueBurst` | 2 | Registration outside the BB asset baseline | GC GBA Station, V0–V2 Battery |
| `UnavailableModel` | 6 | Visible or model-backed objects for which the editor has no usable model mapping | Ruins enemy boxes |
| `Unverified` | 6 | Object types whose visual semantics have not been confirmed | Unknown type IDs, EP4 test moving-platform objects |
| **Total** | **75** | All explicitly classified non-static object types; EP4 test door now has an extracted model | |

`StaticModel` objects normally render their loaded asset and are not included in the table. A
static asset that loads but contains no usable geometry falls back to the yellow cylinder. A
missing static asset or load failure remains an error. Player Sets use an editor marker if their
character asset fails to load.

## Quest Editor Box Items

Specializable item boxes have a decoded item editor with named BB items and category-specific fields.
Raw parameter words and redundant exact-item summaries are omitted. Random-category mode describes a generated category rather
than claiming a fixed item. Client evidence, format constraints, and regeneration instructions
are in [Box item definitions](../psolib/QUEST_BOX_ITEM_DEFINITIONS.md).

## Quest Editor Entity Directions

The quest editor can display cyan facing-direction arrows for every object and NPC in the current
area, including materialized Challenge Mode monsters after applying a seed. The shared
**Object & NPC Directions** setting is available from both the **View** menu and the
3D view context menu, and is disabled by default.

PSO entities face local positive Z before rotation. Each arrow uses the entity's world position and
world rotation, so it shows the final facing direction after room-relative transforms are
applied. The arrows are rendered as instanced helper geometry and update when entities move, rotate,
are added, or are removed. Keep the direction geometry, visibility binding, and transform/lifecycle
coverage together in `EntityDirectionIndicatorContainer` and its tests.

## Quest Editor 2D Map Export

**File -> Export 2D Maps...** writes one top-down PNG per quest area and downloads them as a single
zip (`QuestMapExporter`). The export is a top-down orthographic "slice" of the same 3D scene, not a
separately drawn schematic.

- **Background** is always the flat "Simple View" collision geometry
  (`AreaAssetLoader.loadCollisionGeometry`), regardless of the editor's current Simple View toggle.
  It reads cleaner from above than the textured render geometry (no roofs). Bounds come from the
  collision geometry, so each image is framed to the walkable floor.
- **Markers** are objects and bosses only, drawn as flat three.js `Sprite`s. Classification lives in
  `MapMarkerIcon.kt`: `MapMarkerIcons.categoryForObject` / `categoryForNpc` map to a
  `MapMarkerCategory`. Regular enemies, minions, and friendly NPCs, plus logical/invisible objects
  (sound emitters, collisions, cameras, particles, spawn points, and any unmapped type), are not
  drawn. `MapMarkerCategory` is the single source of truth: both the on-map marker texture and the
  legend swatch are drawn by the same routine, so changing a symbol updates both.
- **Only areas with entity data are exported.** Pioneer 2 / Lab (area id 0) is always kept even when
  it has no entities.
- **Legend placement.** The map is rendered on its own, then composited onto a wider 2D canvas with
  the legend in a right-hand gutter (`composeWithLegend`), so the legend never overlaps the map. The
  export renderer uses `pixelRatio = 1` to keep that composition predictable.
- **Marker positions** use `roomToWorld` (room-relative position transformed by the room's
  full Euler rotation plus origin, mirroring `QuestEntityModel`); only world X/Z are used, so height
  differences are intentionally flattened.

Maintenance boundaries and interop pitfalls that already caused runtime-only failures:

- JSZip is a CommonJS default export, so `externals/jszip/jszip.kt` binds it with a
  declaration-level `@JsModule`/`@JsNonModule`, not `@file:JsModule` (a file-level module would look
  for a nonexistent named `JSZip` export and fail with "JSZip is not a constructor").
- Pass JSZip options with the typed `obj<JSZipFileOptions>` / `obj<JSZipGenerateOptions>` helper, not
  `js("{ ... }")` object literals (which evaluate to `undefined` at runtime).
- These layers are not exercisable through the stubbed test renderer, so they have dedicated
  headless-browser regression tests (`QuestMapExporterZipTests` runs real `JSZip` + canvas
  `toDataURL`); icon classification and the world-position transform are covered by
  `MapMarkerIconTests` and `QuestMapExporterTests`. The actual WebGL pixel output is not verified in
  tests.

## Quest Editor Free-Roam Lobbies

The Quest Editor uses Ephinea's 30-lobby layout. Lobbies 1–10 use the standard Section ID themes,
11–20 use the Version 2 color reskins, 21–25 use the Episode III card lobbies, and 26–30 use the
Go Ball maps. The editor uses Ephinea's table for every version, although the 15-entry stock GC v3
and BB tables diverge at variant 11 and DC v2 uses its own scenes.

The Lobby map ID is 15 (`0x0F`). Quest scripts use zero-based variant IDs (0–29), while the menu
and DAT filename parser use lobby numbers (1–30). For example, variant 2 displays as Lobby 03
and loads `map_lobby_03`. Render assets and default object DAT files are bundled under
`src/jsMain/resources/assets/areas` and `src/jsMain/resources/assets/quests/lobby/data`.

A loose lobby object DAT can be opened directly when its filename matches a supported lobby asset,
including the legacy Episode III soccer aliases. Because these files contain objects only, a
built-in or loose lobby is saved as a `.dat`; it is not offered as a synthetic `.bin` or `.qst`.

Keep `LOBBY_VARIANTS` in `FreeRoamAreaDefs.kt` in client order. Each entry supplies the displayed
lobby number, the shared basename for geometry, collision and textures, and the object DAT filename.

## Quest Editor Click-to-Place and Event Selection

Entities in the **NPCs** and **Objects** lists (`EntityListWidget`) support both drag-and-drop and
QEdit-style continuous click-to-place (`QuestEditorUiStore.placementEntityType`):

- Clicking an entity card arms click-to-place mode (clicking the same card again disarms; dragging
  an entity into the 3D view continues to work and exits click-to-place mode).
- In the 3D viewport (`QuestInputManager`, `IdleState`, `StateContext.placeEntityAt`), left-clicking
  walkable collision ground (`pickGround`, within a 4 px drag threshold) spawns a new entity at the
  hit point with its ground room and the currently selected event's wave (or wave 0 when no event
  is selected), and pushes an individual `CreateEntityCommand` onto the main undo stack. Off-ground
  clicks, camera drags, and Ctrl-clicks do not spawn entities.
- A top-center viewport banner (`QuestEditorRendererWidget`) shows the active entity name, target
  wave for NPCs, and exit shortcuts. Right-clicking (within 4 px), pressing `Esc` outside editable
  inputs/Monaco/dialogs, switching quests or areas, disabling quest editing, or disposing
  `QuestInputManager` exits placement mode.
- In the **Events** panel (`EventWidget`, `EventsController.isSoleSelectedEvent`), clicking the
  solely selected event card deselects it back to showing all events, while ignoring clicks inside
  interactive controls, double-clicks, text selections, multi-selection narrowing, and clicks that
  pause active playback.

Regression coverage lives in `CreationStateTests` and `EventWidgetTests`.

### web:shared

Contains code used by web, web:assembly-worker and web:assets-generation.
