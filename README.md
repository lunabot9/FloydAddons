# Floyd Addons

[Discord](https://discord.gg/CPMtF6ng6e)

A Fabric client mod for **26.1.2, 26.2, and 26.3**: a module suite with a ClickGUI, HUD, ESP, and
PvP utilities. Mod id `floydaddons`, package root `gg.floyd`.

The module registry, settings, config persistence, event bus, render batching,
and ClickGUI are built on a Fabric scaffold originally derived from
[Odin](https://github.com/odtheking/Odin) (see `THIRD_PARTY_NOTICES.md` for
attribution). Behavior runs against official Mojang mappings.

## Source layout

- `src/main/kotlin/gg/floyd` — mod entry, module registry, settings, ClickGUI, features.
- `src/main/java/gg/floyd/mixin` — Mojang-mapped behavior mixins and accessors.
- `src/main/resources` — Fabric metadata (`fabric.mod.json`, `floydaddons.mixins.json`) and assets under `assets/floydaddons`.

## Module categories

`Render`, `Hiders`, `Player`, `Camera`, `Cosmetic`, `PvP`, `QOL`, `Misc`.

- **Render** — `FloydRender`, `FloydXray`, `FloydAnimations`, `FloydHud`, `FloydMobEsp`, `FloydBlockSearch`
- **Hiders** — `FloydHiders`
- **Player** — `FloydNickHider`, `FloydPlayerSize`
- **Camera** — `FloydCamera`
- **Cosmetic** — `FloydSkin`, `FloydCape`, `FloydConeHat`
- **PvP** — `FloydAutoTotem`, `FloydPlayerEsp`
- **Misc** — `FloydDiscordPresence`, `FloydLocalControl`, `FloydCompatibility`

## Build

```bash
./gradlew :26.1.2:build :26.2:build :26.3:build
./gradlew :26.3:test       # run tests for one Minecraft target
./gradlew :26.3:runClient  # launch exactly one version-specific dev client
```

The built jar requires Fabric Loader, Fabric API, and Fabric Language Kotlin
(see `fabric.mod.json` for pinned versions).
The settings menu runs without OneConfig. PolyCompose and the standalone design
kit are bundled for rendering; Floyd owns the settings controls and configuration.
Check distribution contents with `python scripts/verify-no-oneconfig.py <jar>`.
Build outputs are under `versions/<minecraft>/build/libs/`; use the runtime JAR
matching your Minecraft version. Minecraft 26.1 is no longer built; its final public
build remains available in older GitHub releases.

## Licensing

Declared `BSD-3-Clause AND MIT`. See `LICENSE` and `THIRD_PARTY_NOTICES.md` for
upstream attribution (Odin scaffold and bundled libraries).
