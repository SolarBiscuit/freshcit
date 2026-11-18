# FreshCIT

**Custom Item Textures for Forge 1.20.1. Lightweight, fast, and modpack friendly.**

FreshCIT loads OptiFine/MCPatcher **CIT** resource packs without OptiFine. Named swords get their own textures,
enchanted books show their enchantment, armor and elytras can change with their name or NBT, and enchantments can
have custom glints. Drop it in your `mods` folder and enable your CIT resource packs as usual.

It is a from-scratch rewrite built for large modpacks: small, no conflicts, and no wasted memory.

---

## ✨ Features

- 🗡️ **Item textures and models**: replace an item's texture or its whole model. This covers layered items such as
  potions and spawn eggs, bow and crossbow pull states, and tridents and spyglasses in the inventory.
- 🛡️ **Armor**: replace worn armor textures, including leather overlays and modded armor.
- 🪽 **Elytra**: custom wing textures, which also win over capes. Elytras in the **Elytra Slot** curio slot work too.
- 🌈 **Enchantment glints**: custom glint textures with layers, blend modes, speed, rotation, colour, and the
  `average` / `layered` / `cycle` merge methods.
- 🔍 **All the usual conditions**: item IDs, damage (ranges and percentages), stack size, enchantments and levels,
  main or off hand, weight, and NBT matching. NBT supports `pattern:`, `ipattern:`, `regex:` and `iregex:`, so
  name-based CITs like *"Excalibur"* just work.
- 📁 Reads the `optifine/cit`, `mcpatcher/cit` and `citresewn/cit` folders, with OptiFine-style relative paths
  (`./`, `../`, `~/`).

## ⚡ Why FreshCIT?

| | |
|---|---|
| **Tiny** | About 75 KB, with no bundled libraries. |
| **Fast** | Each item is checked at most once per game tick, and items no CIT can match are skipped right away. |
| **No memory leaks** | Pressing F3+T never leaves old models or graphics buffers behind. Only the textures your item CITs actually use are added to the texture atlas. |
| **Plays nice** | Only uses non-exclusive hooks, so it doesn't fight other mods over the same code. Supports **ModernFix** dynamic resources, and is developed in a 480+ mod pack alongside Embeddium-based renderers, ImmediatelyFast, Oculus and cosmetic armor mods. |
| **Client only** | Install it on clients. Servers don't need it, and it does nothing if a server has it anyway. |

## 📦 Installation

1. Install **Forge 1.20.1** (47.x).
2. Put FreshCIT in your `mods` folder.
3. Enable any CIT resource pack in *Options → Resource Packs*.

Don't use it together with another CIT mod (CIT Resewn, CIT Reforged, Forge CIT); pick one.

## ⚙️ Configuration

`config/freshcit-client.toml`

| Option | Default | What it does |
|---|---|---|
| `enabled` | `true` | Master switch |
| `items` / `armor` / `elytra` / `enchantments` | `true` | Turn each CIT type on or off |
| `logWarnings` | `true` | Log a line for each CIT a resource pack gets wrong |

Changes apply on the next resource reload (**F3+T**).

## 🧩 For resource pack authors

FreshCIT follows the OptiFine CIT format. A few notes:

- A CIT with a key FreshCIT doesn't understand is **never applied** (and logged), rather than matching everything.
- Armor textures are matched by their texture name (`texture.diamond_layer_1=...`). A plain `texture=` is used as a
  fallback for any layer.
- `cit.properties` supports `useGlint`, `cap`, `method`, `fade` and `root_fallback`.
- Broken CITs are skipped with a clear message in the log naming the file and the pack.

## ❓ FAQ

**Does it need OptiFine?** No. It replaces OptiFine's CIT feature and doesn't work alongside OptiFine.

**Fabric?** No, Forge 1.20.1 only. On Fabric, use CIT Resewn.

**Does it support Connected Textures, emissive textures or Custom Entity Models?** No, only CIT. Pair it with
dedicated mods for those.

## 📜 Credits and license

MIT licensed. The CIT format comes from MCPatcher and OptiFine. FreshCIT's behaviour follows
[CIT Resewn](https://github.com/SHsuperCM/CITResewn) by SHsuperCM and
[CIT Reforged](https://github.com/tomwmth/cit-reforged) by tomwmth (both MIT), which are credited in the mod's
`NOTICE` file. The icon is based on CIT Resewn's pickaxe artwork.
