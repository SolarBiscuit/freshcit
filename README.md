<p align="center">
  <img src=".github/readme/freshcit-banner.png" alt="FreshCIT: Custom Item Textures for Forge, Fabric and NeoForge" width="100%">
</p>

# FreshCIT

Custom Item Textures (the MCPatcher/OptiFine CIT resource pack format) for Minecraft 1.20.1 and 1.21.1. Client only:
install it on clients; servers do not need it, and a server that has it anyway loads nothing from it.

| Minecraft | Loader | Jar | Needs |
|---|---|---|---|
| 1.20.1 | Forge 47+ | `freshcit-<version>-mc1.20.1-forge.jar` | |
| 1.20.1 | Fabric | `freshcit-<version>-mc1.20.1-fabric.jar` | Fabric API |
| 1.21, 1.21.1 | Fabric | `freshcit-<version>-mc1.21.1-fabric.jar` | Fabric API |
| 1.21.1 | NeoForge 21.1.62+ | `freshcit-<version>-mc1.21.1-neoforge.jar` | |

All four are built from the same source and have the same features.

## Performance

<p align="center">
  <img src=".github/readme/freshcit-calls.png" alt="Per-call costs of vanilla, CIT Reforged and FreshCIT. Getting a model when a CIT matches: 12.6, 269.9 and 22.8 ns, and 16, 568 and 0 bytes. New item stack: 39.6, 55.7 and 37.8 ns, and 264, 472 and 264 bytes." width="85%">
</p>

<p align="center">
  <img src=".github/readme/freshcit-inventory.png" alt="Time to draw a 36-item inventory screen with vanilla, CIT Reforged and FreshCIT. Plain items: 213, 224 and 220 microseconds. Enchanted items: 683, 1289 and 1207. CIT items: 506, 317 (drawn with the missing texture) and 491." width="85%">
</p>

<p align="center">
  <img src=".github/readme/freshcit-loaders.png" alt="The same screen without and with FreshCIT 1.1.2. Plain items: Forge 1.20.1 213 and 220 microseconds, Fabric 1.20.1 190 and 194, Fabric 1.21.1 147 and 152, NeoForge 1.21.1 162 and 167." width="85%">
</p>

<p align="center">
  <img src=".github/readme/freshcit-reload.png" alt="Resource reload with vanilla, CIT Reforged and FreshCIT. CIT textures shown as missing: 45 of 45 with CIT Reforged, 0 of 45 with FreshCIT. Memory leaked per reload: 0, 4,215,808 and 0 bytes. Reload time: 479, 512 and 478 ms." width="85%">
</p>

## Supported format

| Type | Keys |
|---|---|
| `type=item` (default) | `texture`, `texture.<name>`, `tile`, `model`, `model.<name>` |
| `type=armor` | `texture.<armor texture name>` (e.g. `texture.diamond_layer_1`, `texture.leather_layer_1_overlay`), plain `texture` as a fallback |
| `type=elytra` | `texture` |
| `type=enchantment` | `texture`, `layer`, `blend`, `speed`, `rotation`, `duration`, `r`, `g`, `b`, `a`, `useGlint`, `blur` |

Conditions: `items`/`matchItems` (or the file name, for item and armor CITs), `damage`, `damageMask`, `stackSize`,
`enchantments`/`enchantmentIDs`, `enchantmentLevels`, `hand`, `nbt.<path>`, `components.<component>.<path>` (1.21),
`weight`, `cit_fallback`.
Global `cit.properties`: `useGlint`, `cap`, `method` (`average`, `layered`, `cycle`, `none`), `fade`, `root_fallback`.

CITs are read from `assets/<namespace>/{mcpatcher,optifine,citresewn}/cit/`. A CIT with a key FreshCIT does not
understand never applies (it is logged), matching CIT Resewn.

### Item data on 1.21

Minecraft 1.20.5 replaced item NBT with components. Both kinds of rules work on 1.21:

- `components.<component>[.<path>]=<value>` reads a component as a data pack writes it. The `minecraft:` prefix may be
  left out or shortened to `~`; a written colon needs a backslash: `components.minecraft\:custom_name=pattern:*Excalibur*`.
  On 1.20.1 a CIT with such rules never applies.
- `nbt.<path>=<value>` rules from older packs see the old NBT, rebuilt from the components:

| `nbt.` path | Component |
|---|---|
| `display.Name`, `display.Lore`, `display.color`, `display.MapColor` | `custom_name`, `lore`, `dyed_color`, `map_color` |
| `CustomModelData`, `Damage`, `Unbreakable`, `RepairCost` | `custom_model_data`, `damage`, `unbreakable`, `repair_cost` |
| `Enchantments`, `StoredEnchantments` (`id`, `lvl`) | `enchantments`, `stored_enchantments` |
| `Potion`, `CustomPotionColor` | `potion_contents` |
| `ChargedProjectiles` (`id`, `Count`), `Charged` | `charged_projectiles` |
| `Trim` (`material`, `pattern`), `SkullOwner`, `Fireworks.Flight` | `trim`, `profile`, `fireworks` |
| `map`, `instrument`, `title`, `author`, `generation` | `map_id`, `instrument`, `written_book_content` |
| `BlockEntityTag`, `EntityTag` | `block_entity_data`, `entity_data` |
| anything else | `custom_data`, then `bucket_entity_data` |

The names Minecraft changed since 1.20.1 work too: `sweeping`, `scute` and `grass` mean `sweeping_edge`, `turtle_scute` and
`short_grass`.

If a file has both kinds, only the `components.` rules count and the log says so. That way one file can serve both
versions of the game: 1.20.1 packs keep `nbt.`, 1.21 packs may use either.

## Config

`config/freshcit-client.toml`: `enabled`, `items`, `armor`, `elytra`, `enchantments`, `logWarnings`. Changes apply on
the next resource reload (F3+T).

## Building and testing

One source tree builds every target with [Stonecutter](https://stonecutter.kikugie.dev/). A target is a folder in
`versions/`, named `<minecraft>-<loader>`. Gradle runs on Java 21 or newer (tested with 25) and compiles with Java 17
for 1.20.1 and 21 for 1.21.1, both installed locally.

- `gradlew assemble` makes all jars, in `versions/<target>/build/libs`; `gradlew :1.21.1-fabric:assemble` makes one.
- `gradlew check` runs the unit tests on every target, and fails when shared code uses a mod loader's classes.
- `gradlew :<target>:runClient -PselfTest` opens a flat test world, sets up armor stands and items, logs `[selftest]`
  PASS/FAIL lines, saves `run/<target>/screenshots/freshcit-*.png` and quits. It needs the maintainer's test pack.
  On `1.20.1-forge`, add `-PwithModernFix` (with the ModernFix jar in `libs/`) to test with ModernFix.

Where things go: `platform/<loader>` and `mixin/<loader>` hold everything that touches a loader; `compat/` and the
mixins hold the differences between Minecraft versions (`//? if` comments); the rest is shared as is.

## License

MIT. Behaviour adapted from CIT Resewn and CIT Reforged (both MIT); see `NOTICE`.
