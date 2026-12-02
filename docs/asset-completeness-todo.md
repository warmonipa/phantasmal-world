# Asset completeness audit TODO

Status: **BML/Vol Opt, nonweapon catalog and verified object bindings repaired. The audit remains open.**
The [audit](asset-completeness-audit.md) records 219 bundled corpus files, 179 original-client
object sets and a pre-repair baseline of 6,736 browser cases. After replacing nine damaged
files and adding the missing shared texture, 6,737 cases completed with no Vol Opt errors.
The post-BML baseline of 79 observations (7 errors and 72 texture-reference observations) is tracked
in [post-BML findings](asset-completeness-findings-after-bml.tsv); repeated entry points do
not represent separate root causes. The [repair plan](asset-completeness-repair-plan.md)
and [review ledger](asset-completeness-review-ledger.md) retain unresolved bindings and
visual-validation boundaries. The PW4 and Vol Opt fixes do not establish overall completeness.

## Completed BML/Vol Opt batch

- [x] Fix directory and stream alignment; reject corrupt/partial BML parsing.
- [x] Reject PRS failures, decoded-size mismatches, invalid model/motion payloads and
  incomplete texture archives before exporting their files; fail the extraction command.
- [x] Restore nine damaged files and the missing Part1Sub shared texture with recorded
  source entries and hashes; verify those hashes in the production distribution.
- [x] Add failing regressions and verify real normal/Ultimate model loading.
  Validation: 495 parser tests, 6 extractor tests, 440 browser tests, production build,
  and a clean-directory extraction of 81 byte-identical files with zero mapping failures.
- [ ] Compare the restored presentation against game screenshots; this is a separate
  visual-equivalence gate, not covered by byte identity and successful loading.

PW4 exposed a missing model variant: object `0x223` (`LittleCryotube`), model value 3
(param4 at byte offset 52),
requested `objects/547-3.xj` while variants 0 and 1 and the shared texture were present.
See [rendering fidelity](rendering-fidelity.md#verification) for its source and regression.

## Nonweapon Viewer catalog

- [x] Verify the bundled Ep4 AFS pair against the local BB client and check Ephinea PMT
  selectors against both binary indices.
- [x] Load the 77 Mag and 66 shield model/texture pairs through the Viewer loaders and
  material converter. Retain both roots of the five multipart Mags confirmed by the client.
- [x] Compare representative production previews against original-resource references.
- [ ] Compare against in-game screenshots. Runtime Mag color, placement and animation remain open.

## Inventory and evidence

- [ ] Inventory the actual resource paths requested by Quest Editor and Viewer loaders:
  object model variants and multipart models, NPCs and Ultimate skins, player parts,
  items, area variants, textures, and supported animation/effect resources.
- [ ] Compare loader-supported variants with the bundled quest/free-roam corpus and
  verified client parameter ranges. Include variants absent from the current corpus;
  do not assume a base model proves that every variant is available.
- [x] Resolve `LittleCryotube` variants 0–3 against both original resource packs.
  Figure out the map before choosing the model and texture. PW4 continues to use the standard pack.
- [x] Resolve the five lobby texture and geometry bindings. Preview their verified
  model selectors and seasonal visibility in the Quest Editor.
- [x] Extract the confirmed static assets for 531, 771, 897, 899, 901 and 908.
  Confirm 904–906 use empty draw callbacks and record the BB visual boundary for 138 and 695.
- [x] Verify static selectors for Spider Plant, Saw, Laser Detect, Wide Glass Wall,
  Cactus, Big Brown Rock, Big Black Rocks and Bee Hive. Preserve separate seabed packs.
- [ ] Resolve the remaining object and parameter entries in the
  [classification register](asset-completeness-unresolved-objects.tsv) and
  [variant register](asset-completeness-variant-review.tsv).
- [ ] Locate the BB character scene assembly tables. The 34 unresolved texture-slot cases
  remain open. The qedit assets corroborate the data for 11 classes and have different
  FOmar texture payloads. Establish slot selection and intentional untextured materials
  from the original client.
- [ ] Reassess `UnavailableModel` and `Unverified` classifications with original-resource
  evidence. Keep invisible logic, intentional editor markers, and unsupported runtime
  effects distinct from accidentally missing resources.
- [ ] Record each gap with entry point, object/type and parameters, reproducing quest or
  map, requested path, original resource/version, and status (missing file, wrong mapping,
  parser/conversion failure, or deliberately unsupported behavior).

## Repair and acceptance

- [ ] Extract confirmed missing assets from original resources; record archive entries and
  hashes. Reuse shared textures only after verifying their texture-index mapping.
- [ ] Exercise the real loaders and converters: check nonempty geometry, valid texture
  references and decoding, multipart completeness, and representative variant combinations.
  Inspect rendered output against original-resource previews or game references.
- [ ] Add regressions that fail for each confirmed missing-resource mechanism. Check both
  source assets and the production distribution; do not hide gaps with substitute models,
  silent fallbacks, or reclassification as invisible objects.
- [ ] Update the inventory and rendering documentation as fixes land. Run relevant tests
  and the production build; report unresolved gaps explicitly before closing this TODO.

The audit is complete when every supported resource path has verified assets and loading
coverage, or an explicit, evidence-backed unsupported boundary. File existence alone is
not sufficient.
