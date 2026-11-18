# FreshCIT

Custom Item Textures (the MCPatcher/OptiFine CIT resource pack format) for Forge 1.20.1. Client only: install it on
clients; servers do not need it, and a server that has it anyway loads nothing from it.

## Supported format

| Type | Keys |
|---|---|
| `type=item` (default) | `texture`, `texture.<name>`, `tile`, `model`, `model.<name>` |
| `type=armor` | `texture.<armor texture name>` (e.g. `texture.diamond_layer_1`, `texture.leather_layer_1_overlay`), plain `texture` as a fallback |
| `type=elytra` | `texture` |
| `type=enchantment` | `texture`, `layer`, `blend`, `speed`, `rotation`, `duration`, `r`, `g`, `b`, `a`, `useGlint`, `blur` |

Conditions: `items`/`matchItems` (or the file name, for item and armor CITs), `damage`, `damageMask`, `stackSize`,
`enchantments`/`enchantmentIDs`, `enchantmentLevels`, `hand`, `nbt.<path>`, `weight`, `cit_fallback`.
Global `cit.properties`: `useGlint`, `cap`, `method` (`average`, `layered`, `cycle`, `none`), `fade`, `root_fallback`.

CITs are read from `assets/<namespace>/{mcpatcher,optifine,citresewn}/cit/`. A CIT with a key FreshCIT does not
understand never applies (it is logged), matching CIT Resewn.

## Config

`config/freshcit-client.toml`: `enabled`, `items`, `armor`, `elytra`, `enchantments`, `logWarnings`. Changes apply on
the next resource reload (F3+T).

## Building and testing

- `gradlew build` makes `build/libs/freshcit-<version>-mc1.20.1-forge.jar`. Bump `mod_version` and add a
  `CHANGELOG.md` entry before every rebuild.
- `python -I tools/make_testpack.py .` writes a test resource pack with one CIT of every kind to `run/resourcepacks`.
- `gradlew runClient -PselfTest` opens a flat test world, sets up armor stands and items, logs `[selftest]` PASS/FAIL
  lines, saves `run/screenshots/freshcit-*.png` and quits. Add `-PwithModernFix` (with the ModernFix jar in `libs/`)
  to test against ModernFix dynamic resources.

## License

MIT. Behaviour adapted from CIT Resewn and CIT Reforged (both MIT); see `NOTICE`.
