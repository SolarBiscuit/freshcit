# Commit log

One commit message per built version, newest first, ready to paste. Nothing here is committed automatically.

## 2026-12-31, no new version (the release jars are the same)

```
Measure FreshCIT 1.1.2 against vanilla and CIT Reforged, on real installs

- README: new benchmark pictures and alt texts, all from one results file
- Reload time is now the reload itself; the old figure was the loading screen's fade
- Bench: figures take turns after a shared warm-up, find fields by type (works outside development), write JSON
```

## 1.1.2 (2026-12-29)

```
FreshCIT 1.1.2: fewer reads and log lines while packs load

- Keep the text of model files several CITs use (at most 16 million characters, for one load) instead of opening them per CIT
- Look up cit.properties through the game's namespaces, so zip packs are not scanned for theirs
- Read .properties and model files through one reused buffer
- One debug entry per pack for unknown ids; model mistakes are logged once per reload
- Report model_reads and model_reads_max, with a self-test check
- README: banner, and the benchmark results as pictures
```

## 1.1.1 (2026-12-24)

```
FreshCIT 1.1.1: report the CIT state to RatTest Driver

- CitManager.report: CITs in use per type, skipped files, models that failed or show the missing texture
- On Forge it is offered as op freshcit:state through IMC; without that mod the message is never read
```

## 1.1.0 (2026-12-23)

```
FreshCIT 1.1.0: Fabric 1.20.1, Fabric 1.21.1 and NeoForge 1.21.1 from one source tree

- Build with Stonecutter: one Gradle project per target, ModDevGradle for Forge and NeoForge, Loom for Fabric
- Move loader code to platform.<loader> and mixin.<loader>, version differences to compat; checkLoaderImports enforces it
- Read item components on 1.21: components. rules, and nbt. rules mapped to components
- Replace ForgeConfigSpec with a small reader of the same config file, and Forge tick events with two vanilla mixins
- Unit tests on every target; the self-test runs on all four, also from the built jar in a real install
- Upload configuration (dry run by default)
```

## 1.0.7 (2026-12-23)

```
FreshCIT 1.0.7: armor glints, glints behind translucent blocks, root_fallback and OptiFine value rules

- Hook the renderGlint overload Forge really calls, so custom glints show on worn armor
- Draw custom glints with vanilla's, before translucent terrain; one render type per strength step
- Key the glint context by frame, so nested plain items do not inherit the outer glint
- Fix root_fallback, multi-item sub-models, texture.bow_standby, BOM files and logWarnings on early load
- Support !, exists:, range: and raw: in NBT rules; linear-time name patterns
- Self-test checks for every fix; add .gitattributes
```

## 2026-12-22

```
Repo cleanup: untrack docs/, tools/ and the mod page draft; add commit log
```

## History (from git log when this file was started)

- 2026-11-18 `3228107` Initial commit: FreshCIT source
