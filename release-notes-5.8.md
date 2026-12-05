# Floyd Addons 5.8

## Minecraft support

- Added a Stonecutter target and public build for Minecraft 26.3.
- Retained Minecraft 26.1.2 and 26.2. Dropped the original 26.1 target from new builds; older releases remain available.
- Updated the build tooling and version-specific dependencies for the supported targets.
- Ported input and keybind handling to 26.3's SDL backend, updated custom shaders for its shader compiler, and adapted text/overlay rendering to explicit render attachments.

## Themes and menus

- Added six dark theme presets: Obsidian, Espresso, Petrol, Ember, Acid Night, and Cobalt Ink. The original six presets and existing saved selections are preserved.
- Added a scrollable preset list with a visible track and draggable scrollbar. Custom colors remain saved while trying presets.
- Improved text selection and dragging in menu search fields and the Item Search browser, including selection highlighting and inventory-sidebar input handling.
- Batched menu labels into one rendering pass. Fixed the black Direct Connection screen while retaining a single heading, the animated background, and working address-field/buttons.

## ESP and rendering

- Expanded Player ESP and Mob ESP with Outline, Box, and None highlight modes, Soft/Crisp/Glow outline styles, and adjustable glow strength.
- Added matching ESP color previews and mob health/equipment displays, with overhead and list options.
- Improved overhead nameplate borders, item rendering, GUI scaling, and compatibility with the safe HUD layer. Limited oversized projections near the camera.
- Block Search now follows actual block shapes for Outline, Filled, and Both modes, with the original box outlines available as Wireframe. Shape changes such as rotated stairs and connected fences refresh the highlight.
- Added a rotating China Hat cosmetic with rainbow, gradient, single-color, and theme-color modes.
- Fixed rendering compatibility on the newer Minecraft pipeline, including overlay submission, picture-in-picture texture bounds, panel blur, world projection, X-Ray lighting, and sign text depth.
- Improved custom font rendering alongside Skyblocker and preserved existing player-model and hat behavior on the newer rendering path.

## SkyBlock fixes

- Improved Auto Experiments session resets after login/world changes and when reopening the table after a halted or completed session. Table navigation, confirmation, rewards, and halted games remain manually clickable; active memory games retain click protection.
- Improved nickname and server-ID hiding, including formatted text and scoreboard server identifiers.
- Improved Item Search catalog/acquisition details and native tooltips.
- Improved SkyBlock pack disabling: use known fallback models or the item's actual vanilla model, preserve unknown paper-carried items, and retain textured skull appearance.

## Downloads

Choose the public runtime JAR matching **26.1.2**, **26.2**, or **26.3**. Fabric API and Fabric Language Kotlin are required. SHA-256 checksums accompany the JARs.

Published on the public GitHub repository only. No private extensions or profile-installed JARs are included.
