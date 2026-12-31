# Floyd Addons 6.3

## Updated 6.3 downloads

Download the JAR again if you installed the original 6.3 build.

- **Freelook** returns to first person when switched off or when you cycle perspective. Holding the toggle key or assigning the same key twice no longer causes repeated toggles.
- **Gemstone Tracker** hides after more than five minutes paused. The next qualifying drop brings the overlay back with your previous totals and active mining time.

## Cosmetic previews

- Drag the player in either direction to rotate it. Both axes now respond in the opposite direction from 6.2. Releasing the mouse returns to the 20° view and resumes rotation.
- China Hat now keeps its in-world dimensions when you change Player Size.
- Preview positioning now uses the layout viewport on each axis to account for high-density displays. Native macOS verification is still pending.
- Switching cape images refreshes the texture. The picker skips hidden macOS files, matches accented filenames, and reports missing or unreadable images.

## Settings and rendering

- Module cards unfold from their headers. Switches pulse briefly, Reset opens inside the row, and scrolling eases back at the edges.
- The cosmetic editor dims the background and reveals its controls from the right. Buttons are easier to click, and modules without additional settings have no expansion arrow.
- The renderer skips empty preview passes, reuses hat geometry calculations, and checks preview armor once per game tick or when you toggle it.

## Shared cosmetics

This includes the live sharing update from the refreshed 6.2 download. Update both clients to 6.3. Enable **Shared Cosmetics** and **Share My Appearance** to share your look. Viewers need **Show Other Players** enabled. **Share Cape Texture** separately opts in to publishing the selected cape pixels and animation timing to the public cosmetics service.

## Installation

Choose one Fabric JAR for Minecraft **26.1.2**, **26.2** or **26.3**. Install Fabric API for your Minecraft version and Fabric Language Kotlin **1.14.4+kotlin.2.5.0** or newer. Floyd Addons runs independently of OneConfig.

Verify downloads with `SHA256SUMS`. [Full changes since 6.2](https://github.com/lunabot9/FloydAddons/compare/v6.2...v6.3)
