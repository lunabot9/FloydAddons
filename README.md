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
- `src/main/java/gg/floyd/capture` — the read-only Gameplay Capture recorder and its archive writer.
- `src/main/resources` — Fabric metadata (`fabric.mod.json`, `floydaddons.mixins.json`) and assets under `assets/floydaddons`.

## Module categories

`Render`, `HUD`, `Theme`, `Hiders`, `Cosmetic`, `Camera`, `PvP`, `QoL`, `Misc`, `Agent`.
Declared once in `Category.kt`; `ModuleCatalog.kt` assigns every module to its category and fixes the
order the settings screen, `/fa` sidebar and legacy GUI list them in. The secondary panel Click GUI
keeps the category order but sorts each panel's modules by name width.

- **Render** — X-Ray, Mob / Sparkling Critter / Floor Drop / Player ESP, Sven Solver, Block Search, Custom Sky, Time Changer, Dark Mode, Animations, Crosshair Changer, 3rd Person Crosshair, Custom Hub Map, SkyBlock Pack Disabler
- **HUD** — HUD, Inventory HUD, Custom Scoreboard, Day Tracker, Music Overlay, Notifier, Fell Notification, Mining Ability Ready, Sack Tracker, Gemstone Tracker, SkyBlock LVL 7 Guide
- **Theme** — UI Theme, Panel Style, Font, Click GUI, Custom Main Menu
- **Hiders** — the visual hiders (including Hide Others Slayer Bosses), then the privacy group: Server ID Hider, Profile ID Hider, Nick Hider, Spoof Client Brand, Mod Hider, Hide Watchdog Messages
- **Cosmetic** — Custom Skin, Custom Cape, Cone Hat, China Hat, Player Model, Player Size, Shared Cosmetics
- **Camera** — Freecam, Freelook, F5 Customizer
- **PvP** — Auto Clicker, Auto Totem, Loadout Swapper
- **QoL** — Auto Experiments, Sack Supercraft, Item Search
- **Misc** — Calculator, Discord Presence, Local Control, Gameplay Capture, Taskbar Icon, Window, Update Checker, Focus Loss Prevention
- **Agent** — Companion

Saved configs key modules by name, so moving a module between categories never touches a config.
Renaming one needs an alias in `ModuleConfig` (`Neck Hider` loads into `Nick Hider`).

## Gameplay Capture

A one-time chat invitation offers to enable **Gameplay Capture**, or you can turn it on in **Misc**. Press **F9** to start or stop a recording and **F10**
to drop a bookmark (both rebindable). A movable `REC` badge shows the elapsed time and file size. Finished
captures are saved as `.skycap.gz` files in `<game directory>/floydaddons/captures/`; the chat confirmation links
the folder, and the module's **Open Captures Folder** button opens it. `/floyd capture` shows the status, with
`toggle`, `bookmark`, `list`, `export` (finish the recording or link the latest capture) and `open`.

Capture only reads the game: it never presses keys, sends packets, changes game state or connects to the
network. It never records chat, player names, UUIDs, server addresses, the scoreboard, coins or purse, custom item
names or lore, or menu text; item, block, entity and dimension names are kept only when they are on a fixed list of
public vanilla and SkyBlock IDs. Check a server's rules before recording there.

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
