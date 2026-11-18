# FreshCIT changelog

## 1.0.6
Fixes and speed-ups from triaging an external (AI-written) audit; see `docs/FreshCIT Mod Bug Analysis.md` for what
was and wasn't accurate.
- CIT results now stay cached on a stack across ticks while it keeps the same NBT tag object and count, re-checked
  at least once a second. Before, every visible stack re-tested its CITs every tick; with packs that put ~100 name
  patterns on one item (nongko's Fantasy Weapons) a 36-sword inventory took 926 µs per redraw across ticks, now
  ~500 µs (vanilla: ~590 µs), with 19% less allocation.
- A stack whose tag is replaced or whose count changes is re-tested at once, instead of up to a tick later.
- CITs with a `hand=` condition are never cached, so an item in the off hand and the same stack in the GUI no
  longer share one result.
- Name and lore conditions understand `§` colour codes: a rule written with codes (`§6Excalibur`) matches a
  JSON-coloured name, and a plain rule matches a name whose JSON text embeds codes. Existing matches are unaffected.
- If an item render throws and another mod catches the exception (JEI and EMI do), the glint state that render left
  open is now cleared at the next frame, instead of giving later items the wrong glint.

## 1.0.5
Fixes for what RatPack's log showed with nongko's Fantasy Weapons and Cheetah's swords:
- Texture and model names that differ from the file only in capitals (`item/Aress` for `aress.png`) now find the file.
  12 of Cheetah's swords showed the missing texture because of this.
- Capitalised paths are no longer handed to every resource pack. Folder packs and the vanilla pack logged an ERROR
  (`Invalid path …`) for each one, 174 lines per reload; they are now only looked up in the CIT's own pack.
- A CIT model json with an invalid texture, parent or override name (for example a Blockbench export keeping a path
  from the author's PC) loads with that name lowercased, or dropped when it can never be valid, instead of skipping
  the whole CIT. Faces that used a dropped texture show the missing texture, with a warning.
- An explicit `model=` or `texture=` that can't be found falls back to the file named like the `.properties` file,
  with a warning (fixes a typo in nongko's `calamity_blade_thin`).
- Items and enchantments a pack lists but this game doesn't have (from newer Minecraft versions) are logged once per
  pack as a summary, instead of one warning per occurrence (216 lines for nongko's pack).
- After models bake, CIT models that still show the missing texture are listed once per pack.
- The block atlas source reuses the files the loader found instead of looking each one up again.

## 1.0.4
- Properties values without a namespace (`model=item/x`, `texture=item/x`) now look in the properties file's own
  namespace first, then `minecraft`, as CIT Resewn does. Packs that keep their CITs under their own namespace
  (Obscuria's Stylized Potions: `assets/stylized_potions/optifine/cit`) were skipped entirely with "cannot find".
- A `cit.properties` placed inside the `cit` folder (a misplaced global file) is ignored instead of warned about.

## 1.0.3
- Less overhead on items without CITs: the `ItemRenderer.getModel` hook is now a `@ModifyVariable` (no callback
  object allocated per call), and the `ItemStack.hasFoil` hook is gone. Its job, dropping the default glint when a
  pack sets `useGlint=false`, now happens in the glint buffer hooks, which only run while an item is drawn.
- Item, armor and elytra render hooks only set up glint state for stacks that can get a custom glint (a one-line
  check). Benchmarks showed the full bookkeeping inside vanilla's `ItemRenderer.render` slowed every item ~15%.
- Custom glint layers are chained with the same two-way vertex consumer vanilla uses, instead of
  `VertexMultiConsumer.Multiple`. The extra consumer type made the JIT stop inlining vanilla's vertex writes, which
  slowed every item drawn after the first custom glint by ~15% (CIT Reforged has the same problem).
- The glint texture matrix is reused instead of allocated on every glint draw.
- Dev: `gradlew runClient -Pbench=<label>` benchmark (`-PnoFreshCit`, `-PwithCitReforged`, `-PreforgedVersion`).

## 1.0.2
- Mod list logo: a purple pickaxe based on the CIT Resewn artwork, without its outline (`tools/make_logo.py`).
  `docs/icon-512.png` is the same art at mod page icon size.

## 1.0.1
- The config switches now also apply to the first resource load. RatPack starts that load before Forge reads client
  configs, so 1.0.0 ignored `freshcit-client.toml` until the first F3+T; the file is now read directly in that case.
- Dev: `gradlew runServer` run (folder `run-server`) for checking the jar on a dedicated server.

## 1.0.0
First release. A from-scratch, client-only Forge 1.20.1 implementation of MCPatcher/OptiFine Custom Item Textures,
written to replace CIT Reforged 1.0.5-ratpatch in RatPack 2.9.

- CIT types: `item` (texture and model replacements, `texture.<name>` / `model.<name>` sub-textures and sub-models,
  layered models such as potions, bow/crossbow pulling states, tridents and spyglasses in GUI), `armor`, `elytra`
  (also elytras worn in the Elytra Slot curio slot), and `enchantment` (custom glints with blend modes, layers, speed,
  rotation, colour and the cit.properties `method`/`cap`/`fade`/`useGlint` settings).
- Conditions: `items`/`matchItems`, `damage` (ranges, percentages, `damageMask`), `stackSize`, `enchantments`/
  `enchantmentIDs`, `enchantmentLevels`, `hand`, `nbt.*` (exact, `pattern:`, `ipattern:`, `regex:`, `iregex:`, `*`
  wildcards, list indices and `count`, JSON text names), `weight`, `cit_fallback`, `root_fallback`.
- Reads `mcpatcher/`, `optifine/` and `citresewn/` roots; OptiFine `./`, `../` and `~/` paths.
- Compatibility: no `@Redirect`/`@Overwrite`/MixinExtras, so it no longer fights Iron Ladders over `ModelBakery`;
  unique `freshcit.refmap.json`; works with ModernFix dynamic resources; nothing loads on a dedicated server.
- Performance and memory: CIT lookups are cached per stack for one client tick in a single lazily created field
  (CIT Reforged allocated four cache objects for every ItemStack ever created, server side included); caches hold
  indices, so stacks never keep old baked models alive after F3+T; only textures that item CITs actually use are added
  to the block atlas; glint render types and their vertex buffers are reused across reloads instead of leaking native
  memory on every reload; JSON item names are parsed once, not on every frame.
- Client config (`config/freshcit-client.toml`): master switch, per-type switches, warning logging.
