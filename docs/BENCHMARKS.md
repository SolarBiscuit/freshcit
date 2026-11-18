# FreshCIT benchmarks

FreshCIT 1.0.3 against CIT Reforged 1.0.5-ratpatch, upstream CIT Reforged 1.0.2 and no CIT mod at all.

**Setup.** Forge 1.20.1-47.4.16 dev client, Java 17.0.20 (Temurin), Windows 11. Each configuration loads only the
mod under test. Resource packs: the FreshCIT test pack (47 item CITs including the EBE pack's 40 enchanted books,
1 armor, 1 elytra, 2 enchantment CITs) plus *EBE 1.20.x v1.1*.

**Method.** `gradlew runClient -Pbench=<label>` (source: `src/main/java/com/solarbiscuit/freshcit/dev/Bench.java`).
Measured on the render thread at the title screen, after warm-up:
- Time comes from `System.nanoTime()`.
- Allocation comes from the JVM's per-thread allocated-bytes counter.
- Each figure is the median of 5 repetitions within a run, then the median of 3 separate game launches. Ranges show
  the lowest and highest launch.
- "Grid" = drawing 36 items through `GuiGraphics.renderItem` and flushing the buffers, i.e. one inventory screen.

## Per-call costs

| Metric | Vanilla | CIT Reforged 1.0.2 | CIT Reforged 1.0.5-ratpatch | **FreshCIT 1.0.3** | FreshCIT vs ratpatch |
|---|---:|---:|---:|---:|---:|
| `new ItemStack`: time | 46.8 ns | 67.0 ns | 65.4 ns | **44.7 ns** | 1.46× faster |
| `new ItemStack`: allocated | 264 B | 472 B | 472 B | **264 B** | −208 B (−44%) |
| `ItemStack.copy()` plain: time | 131.0 ns | 154.0 ns | 153.6 ns | **125.5 ns** | 1.22× faster |
| `ItemStack.copy()` plain: allocated | 552 B | 760 B | 760 B | **552 B** | −208 B (−27%) |
| `getModel`, CIT matches (cached): time | 11.3 ns | 256.4 ns | 253.3 ns | **20.2 ns** | 12.5× faster |
| `getModel`, CIT matches (cached): allocated | 16 B | 592 B | 592 B | **16 B** | 37× less |
| `getModel`, item has CITs, none match (cached): time | 11.2 ns | 34.3 ns | 34.4 ns | **19.3 ns** | 1.78× faster |
| `getModel`, item has CITs, none match (cached): allocated | 16 B | 104 B | 104 B | **16 B** | 6.5× less |
| `getModel`, item without CITs: time | 11.1 ns | 30.6 ns | 30.9 ns | **21.2 ns** | 1.46× faster |
| `getModel`, item without CITs: allocated | 16 B | 104 B | 104 B | **16 B** | 6.5× less |
| New stack + `getModel`, CIT matches: time | 457.4 ns | 1153.1 ns | 1128.8 ns | **617.6 ns** | 1.83× faster |
| New stack + `getModel`, CIT matches: allocated | 1528 B | 2576 B | 2576 B | **1576 B** | −1000 B (−39%) |
| New stack + `getModel`, no match: time | 142.6 ns | 320.9 ns | 326.6 ns | **192.3 ns** | 1.70× faster |
| New stack + `getModel`, no match: allocated | 568 B | 1144 B | 1144 B | **616 B** | −528 B (−46%) |

"New stack" includes copying the stack, as when a server resends inventory contents. Overhead over vanilla on that
path is +160 ns / +48 B for FreshCIT and +671 ns / +1048 B for the ratpatch.

## Rendering (one 36-item inventory screen)

| Grid | Vanilla | CIT Reforged 1.0.2 | CIT Reforged 1.0.5-ratpatch | **FreshCIT 1.0.3** |
|---|---:|---:|---:|---:|
| Plain items (no CITs, no enchantments): time | 310.7 µs (301–311) | 329.7 µs (314–332) | 308.2 µs (307–317) | **310.3 µs (302–314)** |
| Plain items: allocated | 209.2 KB | 214.7 KB | 214.7 KB | **212.2 KB** |
| Enchanted, 2 custom glint layers + vanilla glint: time | 971.8 µs* | 1728.9 µs (1717–1774) | 1638.9 µs (1636–1737) | **1689.9 µs (1593–1698)** |
| Enchanted, 2 custom glint layers + vanilla glint: allocated | 481.1 KB* | 574.2 KB | 574.2 KB | **543.1 KB** |
| CIT test items (models, textures, books): time | 686.7 µs* | 466.5 µs† | 438.5 µs† | **656.7 µs** |

\* Vanilla draws only its own single glint and the original item models, so it does less work on these rows.
† Not comparable: CIT Reforged draws the missing texture for these CITs (next table), which is cheaper to render.

## Correctness, memory and loading

| Metric | Vanilla | CIT Reforged 1.0.2 | CIT Reforged 1.0.5-ratpatch | **FreshCIT 1.0.3** |
|---|---:|---:|---:|---:|
| Texture-based CIT models showing the missing (purple/black) texture | n/a | 45 / 45 | 45 / 45 | **0 / 45** |
| Enchanted books replaced (EBE pack) | 0 / 39 | 39 / 39 | 39 / 39 | **39 / 39** |
| Extra fixed vertex buffers registered | 0 | 14 | 14 | **2** |
| Native vertex-buffer memory orphaned per F3+T (never freed) | 0 B | 4,215,808 B | 4,215,808 B | **0 B** |
| …after 3 reloads | 0 B | 12,647,424 B | 12,647,424 B | **0 B** |
| Full resource reload (F3+T), median of 9 | 3053 ms | 3045 ms | 3054 ms | **3053 ms** |
| Block atlas | 1024×512, 1584 sprites | 1024×512, 1584 | 1024×512, 1584 | **1024×512, 1632** |
| Jar size | — | 221,864 B | 219,246 B | **75,293 B** |

Notes:
- The orphaned memory is 7 buffers per enchantment CIT per reload (2 enchantment CITs here). The figure shows the
  buffers after they had been drawn into, which grows them.
- Reload time is the same for all four within noise, because FreshCIT reads CITs in parallel with vanilla loading
  (93–233 ms on a worker thread, per its log line). CIT Reforged leaves CIT textures out of the atlas entirely, which
  is why its sprite count doesn't change and its textures render missing.

## 1.0.6: many name-based CITs on one item

Test pack with 100 `nbt.display.Name=ipattern:*blade NNN*` CITs on `iron_sword`, like nongko's Fantasy Weapons. The
grid is 36 named iron swords (names matching early, late and no candidates), with one client tick between redraws,
as in game. Medians, with launches interleaved in one session:

| Grid | Vanilla | FreshCIT 1.0.5 | **FreshCIT 1.0.6** |
|---|---:|---:|---:|
| 36 named swords, re-rendered across ticks: time | 593 µs (n=3) | 926 µs (n=3) | **497 µs** (n=6) |
| 36 named swords, re-rendered across ticks: allocated | 452 KB | 440 KB | **357 KB** |
| Plain items (no CITs), same session | 325 µs (n=3) | — | **313 µs** (n=6) |

1.0.5 re-tested every visible stack's CITs every tick. 1.0.6 keeps results while the stack keeps the same NBT tag
object and count, and re-checks at least once a second.

Note: results vary by 10–15% between sessions (machine state), so compare runs interleaved in one session.

## Reproducing

```
gradlew runClient -Pbench=vanilla -PnoFreshCit
gradlew runClient -Pbench=reforged -PnoFreshCit -PwithCitReforged
gradlew runClient -Pbench=reforged-1.0.2 -PnoFreshCit -PwithCitReforged "-PreforgedVersion=1.0.2"
gradlew runClient -Pbench=freshcit
```

Put the CIT Reforged jars in `libs/` as `citreforged-mc1.20.1-<version>.jar`. Results are written to `run/bench-<label>.txt`.
