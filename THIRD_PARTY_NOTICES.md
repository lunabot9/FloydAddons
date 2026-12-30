# Third-Party Notices

## Module toggle sound

`assets/floydaddons/sounds/ui/module_toggle.ogg` is the unmodified UI click from
[Polyfrost OneConfig](https://github.com/Polyfrost/OneConfig), originally
`assets/oneconfig/sounds/ui/click.ogg` in versions 1.4.2 and 1.9.5.
It is included under the upstream [LGPL-3.0](https://www.gnu.org/licenses/lgpl-3.0.html)
with [Polyfrost's additional terms](https://polyfrost.org/legal/oneconfig/additional-terms).
FloydAddons plays the audio directly and includes no OneConfig code.

## Standalone SkyBlock item search catalog

`assets/floydaddons/data/item_search.json` contains item names, lore, icon metadata,
and crafting recipe data from [NotEnoughUpdates-REPO](https://github.com/NotEnoughUpdates/NotEnoughUpdates-REPO),
copyright (c) 2020 Moulberry, under the MIT License. The full license is included
alongside the catalog as `item_search-LICENSE.txt`; the source revision is embedded
in the catalog. Regenerate with `python scripts/update-item-search-catalog.py`.
The search implementation and UI are original FloydAddons code; no Firmament or
Roughly Enough Items code is bundled.

This repository combines:

- PolyCompose 3.1.5 and the standalone Polyfrost design UI/tokens 0.1.0 libraries,
  distributed unmodified as nested dependencies. Their LGPL-3.0 licenses and
  dependency notices remain in the upstream jars; the design kit also carries
  the Additional Terms Applicable to OneConfig. OneConfig itself is not bundled.
  Rendering library source: https://github.com/Polyfrost/PolyCompose
  Additional terms: https://polyfrost.org/legal/oneconfig/additional-terms

- Odin scaffold code from `odtheking/Odin`, licensed under BSD 3-Clause. See `LICENSE`.
- Vendored FloydAddons source under `vendor/floydaddons-fabric`, whose Fabric metadata declares `MIT` licensing.
- SkyBlock pack-disabling fallback logic and generated item data adapted from an
  upstream `Noamm9/PackDisabler` codebase at commit `20633a24cdb490c9d6d4fcb2ddb215636e298069`,
  dedicated to the public domain under CC0-1.0. Its item data is sourced from
  `NotEnoughUpdates/NotEnoughUpdates-REPO`.
  Hypixel fallback pack assets retain their separate license inside the ZIP;
  see `src/main/resources/floyd_skyblock_pack_CREDITS.txt` for pack provenance.
- Auto Clicker behavior adapted from `skies-starred/OdinClient`, copyright 2026 Starred,
  licensed under the BSD 3-Clause License.

## OdinClient Auto Clicker BSD 3-Clause Terms

Copyright (c) 2026, Starred

Redistribution and use in source and binary forms, with or without modification, are permitted
provided that the following conditions are met:

1. Redistributions of source code must retain the above copyright notice, this list of conditions
   and the following disclaimer.
2. Redistributions in binary form must reproduce the above copyright notice, this list of
   conditions and the following disclaimer in the documentation and/or other materials provided
   with the distribution.
3. Neither the name of the copyright holder nor the names of its contributors may be used to
   endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR
IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR
CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER
IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT
OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

The active Fabric metadata therefore declares `BSD-3-Clause AND MIT`.

Exact source baselines are recorded in `PROVENANCE.md`.

## Tung Tung Sahur visual reference

The Floyd player-model cosmetic includes an original low-poly recreation informed by
"tung tung tung sahur ffree fire skin" by rocklee.ff (rocklee.ff123):
https://sketchfab.com/3d-models/tung-tung-tung-sahur-ffree-fire-skin-1388ca1f7c0242ac9225ea129c724e32

The reference is licensed under Creative Commons Attribution 4.0:
https://creativecommons.org/licenses/by/4.0/

## Roboto font presets

Roboto Regular and Roboto Medium are distributed under the Apache License 2.0.
Source: https://github.com/googlefonts/roboto/tree/38062f4b4a0be4346d07a928408da21602545e9e/src/hinted
The license is included at `assets/floydaddons/fonts/oringo/LICENSE.txt`.
Tahoma presets resolve locally installed font files; Tahoma is not bundled or redistributed.

## Low Poly Tung asset source

The `Low Poly Tung` cosmetic bundles a player OBJ/texture asset adapted from the public
`scoliossis/Model-Modifier` example resource pack:
https://github.com/scoliossis/Model-Modifier

Only the example pack asset and the minimum OBJ parser/render math needed to display it in
FloydAddons were ported.

## FloydAddons MIT Terms

The vendored FloydAddons snapshot does not include a standalone license file;
its `app/src/main/resources/fabric.mod.json` declares `MIT`. The MIT license
terms are:

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## JLayer 1.0.1

The unmodified JLayer MP3 decoder (`javazoom:jlayer:1.0.1`) is included under the GNU LGPL 2.1.
Copyright JavaZOOM and contributors. The LGPL license and unmodified corresponding source
are bundled under `META-INF/licenses/jlayer/`. Upstream source distribution:
https://repo.maven.apache.org/maven2/javazoom/jlayer/1.0.1/jlayer-1.0.1-sources.jar
Project: https://central.sonatype.com/artifact/javazoom/jlayer/1.0.1
