# Floyd Addons 5.9

## Mining and Slayer features

- Added Gemstone Tracker with coins/hr and gems/hr, selectable gemstone quality, Bazaar/NPC pricing, and a movable HUD panel. Mining sessions survive world/server changes and clear after a configurable idle timeout or manual reset.
- Added Hide Others Slayer Bosses under Hiders. It hides confirmed bosses and associated holograms owned by other players while preserving your own bosses, players, and unconfirmed mobs.

## Dark Mode and ESP

- Dark Mode now dims HUD panels and their text together with the world, including the F3 debug overlay and autosave indicator during gameplay. Inventory screens, tooltips, the HUD editor, and other foreground UI remain readable.
- Prevented double darkening of blurred HUD panels with the new tint order.
- Improved ESP nameplate layering behind HUD panels and screen suppression. Starred mobs retain their outline/box highlight without redundant overhead panels.
- Fixed the Slayer rendering hook for Minecraft 26.3.

## Calculator, sacks, and item models

- Added mouse-wheel scrolling and older-result recall to calculator history.
- Updated Item Search acquisition information and the Sack Supercraft catalog for newer sacks and items, including copper and Beginner sacks.
- Fixed repeated/capped Supercraft recipes acting on a stale recipe screen before the requested menu opens.
- Preserved SkyBlock custom entity item models when disabling the server item pack, so item-built mobs keep their appearance.
- Added minutes:seconds formatting for duration settings and corrected the China Hat description.

## Compatibility and downloads

- Includes the main-branch OneConfig 1.11 / PolyCompose 3.1.5 compatibility update.
- Supports Minecraft **26.1.2**, **26.2**, and **26.3**. Download the matching runtime JAR; **Fabric API** and **Fabric Language Kotlin 1.14.4+kotlin.2.5.0 or newer** are required.
- Public runtime JARs and SHA-256 checksums are attached to this GitHub release.
