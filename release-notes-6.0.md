# Floyd Addons 6.0

## Tier V Sven Solver

Enable **Render → Sven Solver** to track the possessed wolf in your own Packmaster Soul fight.

- The first highlight appears when the Soul clearly flies toward a wolf. The solver checks the landing and updates the target if the Soul changes course.
- The second possession uses the Soul’s landing, even when the flight is hidden. The marker clears during the damage phase and stops in the final phase.
- The wolf gets a glow and a **POSSESSED** label in your Mob ESP color. A matching tracer runs from the crosshair to the wolf. Turn off **Tracer** to keep just the glow and label.
- The solver works independently of Mob ESP. It checks the boss owner and wolf names and handles gaps in entity IDs. If the target is ambiguous, the marker may wait until the landing.

## Item Search and Magic Find

- Switch between **Base** and **MF** on mob drops to compare base odds with personalized estimates. The selected view stays active as you follow drops to other items.
- Run `/mf` or select **Scan Magic Find** to refresh your stats, equipped gear and Bestiary data. Item Search can also read Bestiary progress through SkyBlockPv when installed.
- Hover over a drop to see its base chance, estimated odds and applicable bonuses. Estimates account for equipped gear, mob-specific bonuses and armor or weapon drop bonuses. When data is missing, you can set fallback values or use the base odds.

## Gemstone Tracker

Enable **Pause When Idle** to keep your totals when the idle timer expires. The HUD shows **Paused**, session time and hourly rates freeze, and mining resumes the session automatically. The default behavior still resets the session after the timeout.

## Other changes

- Updated the Discord invite in the ClickGUI and README.
- Simplified the build to use Floyd Addons branding only.

## Downloads

Choose **one** Fabric JAR matching your Minecraft version — **26.1.2**, **26.2** or **26.3**. Install Fabric API and Fabric Language Kotlin **1.14.4+kotlin.2.5.0** or newer. The attached `SHA256SUMS` file lists the checksums for all three JARs.

[Full changes since 5.9](https://github.com/lunabot9/FloydAddons/compare/v5.9...v6.0)
