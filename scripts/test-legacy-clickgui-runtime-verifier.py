#!/usr/bin/env python3
"""Offline tests for verify-legacy-clickgui-runtime.py."""

from __future__ import annotations

import importlib.util
import json
import tempfile
import unittest
import unittest.mock
from pathlib import Path
from typing import Any, Callable

# The module browser panels the fake draws, in draw order, with the rows each one lists when expanded.
BROWSER_PANELS = {
    "Render": ("X-Ray", "Mob ESP", "Stalk Player"),
    "HUD": ("Inventory HUD", "Custom Scoreboard"),
    "Misc": ("Instance Name",),
    "Camera": ("Freecam", "Freelook", "F5 Customizer"),
    "Hiders": ("Nick Hider", "No Armor"),
    "Cosmetic": ("Cape", "Cone Hat", "Custom Skin", "Player Size"),
}


def load_verifier() -> Any:
    path = Path(__file__).with_name("verify-legacy-clickgui-runtime.py")
    spec = importlib.util.spec_from_file_location("legacy_clickgui_verifier", path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Could not load {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class LegacyClickGuiRuntimeVerifierTest(unittest.TestCase):
    def setUp(self) -> None:
        self.verifier = load_verifier()
        self.verifier.time.sleep = lambda _seconds: None

    def test_accepts_old_module_row_click_semantics(self) -> None:
        proof = self.verifier.verify_legacy_clickgui(FakeClient())

        self.assertEqual("X-Ray", proof["xrayLeftClick"]["popup"])
        self.assertEqual(False, proof["xrayLeftClick"]["before"])
        self.assertEqual(True, proof["xrayLeftClick"]["after"])
        self.assertEqual(["Opacity"], proof["xrayLeftClick"]["entries"])
        self.assertEqual(["Edit Blocks"], proof["xrayLeftClick"]["extras"])
        self.assertEqual(0.5, proof["xrayLeftClick"]["opacitySliderClick"]["before"])
        self.assertNotEqual(0.5, proof["xrayLeftClick"]["opacitySliderClick"]["after"])
        self.assertAlmostEqual(0.5, FakeClient.latest.xray_opacity, places=2)
        self.assertEqual("X-Ray", proof["xrayEditBlocksExtraInput"]["popup"])
        self.assertEqual("XRAY_BLOCKS", proof["xrayEditBlocksExtraInput"]["expandedExtra"])
        self.assertEqual("minecraft:barrier", proof["xrayEditBlocksExtraInput"]["block"])
        self.assertTrue(proof["xrayEditBlocksExtraInput"]["afterAddContains"])
        self.assertFalse(proof["xrayEditBlocksExtraInput"]["afterRemoveContains"])
        self.assertNotIn("minecraft:barrier", FakeClient.latest.xray_opaque_blocks)
        self.assertEqual("Mob ESP", proof["mobEspRightClick"]["popup"])
        self.assertEqual(False, proof["mobEspRightClick"]["before"])
        self.assertEqual(False, proof["mobEspRightClick"]["after"])
        self.assertEqual(
            [
                "Tracers", "Highlight", "Outline Look", "Glow Strength", "Display", "Show Health", "Show Equipment",
                "Overhead Scale", "Border = ESP Color", "Star Mobs", "Default ESP Color", "Tracer Color",
            ],
            proof["mobEspRightClick"]["entries"],
        )
        self.assertEqual(["Edit Filters"], proof["mobEspRightClick"]["extras"])
        self.assertEqual(False, proof["mobEspRightClick"]["tracersPopupClick"]["before"])
        self.assertEqual(True, proof["mobEspRightClick"]["tracersPopupClick"]["after"])
        self.assertFalse(FakeClient.latest.mob_tracers)
        self.assertEqual(False, proof["mobEspRightClick"]["defaultEspColorChromaClick"]["before"])
        self.assertEqual(True, proof["mobEspRightClick"]["defaultEspColorChromaClick"]["after"])
        self.assertFalse(FakeClient.latest.mob_default_chroma)
        self.assertEqual("Mob ESP", proof["mobEspEditFiltersExtraInput"]["popup"])
        self.assertEqual("MOB_FILTERS", proof["mobEspEditFiltersExtraInput"]["expandedExtra"])
        self.assertEqual("FloydVerifierMob", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertTrue(proof["mobEspEditFiltersExtraInput"]["afterAddContains"])
        self.assertFalse(proof["mobEspEditFiltersExtraInput"]["afterRemoveContains"])
        self.assertNotIn("FloydVerifierMob", FakeClient.latest.mob_name_filters)
        self.assertTrue(proof["xrayPageControls"]["entriesPresent"])
        self.assertEqual("minecraft:barrier", proof["xrayPageControls"]["block"])
        self.assertTrue(proof["xrayPageControls"]["removeClickHandled"])
        self.assertFalse(proof["xrayPageControls"]["afterContains"])
        self.assertEqual(proof["xrayPageControls"]["beforeContains"], proof["xrayPageControls"]["restoredContains"])
        self.assertNotIn("minecraft:barrier", FakeClient.latest.xray_opaque_blocks)
        self.assertEqual("Instance Name", proof["instanceTitleStringEdit"]["popup"])
        self.assertEqual(["Instance Title"], proof["instanceTitleStringEdit"]["entries"])
        self.assertEqual("", proof["instanceTitleStringEdit"]["before"])
        self.assertEqual("Floyd Runtime Title", proof["instanceTitleStringEdit"]["after"])
        self.assertEqual("", FakeClient.latest.instance_title)
        self.assertEqual(["Speed"], proof["cameraPopupControls"]["freecam"]["entries"])
        self.assertNotEqual(
            proof["cameraPopupControls"]["freecam"]["speedClick"]["before"],
            proof["cameraPopupControls"]["freecam"]["speedClick"]["after"],
        )
        self.assertEqual(["Distance"], proof["cameraPopupControls"]["freelook"]["entries"])
        self.assertNotEqual(
            proof["cameraPopupControls"]["freelook"]["distanceClick"]["before"],
            proof["cameraPopupControls"]["freelook"]["distanceClick"]["after"],
        )
        self.assertEqual(
            ["Disable Front Cam", "Disable Back Cam", "No Third-Person Clipping", "Scrolling Changes Distance", "Reset F5 Scrolling", "Camera Distance"],
            proof["cameraPopupControls"]["f5Customizer"]["entries"],
        )
        for label in ["Disable Front Cam", "Disable Back Cam", "No Third-Person Clipping", "Scrolling Changes Distance", "Reset F5 Scrolling"]:
            self.assertFalse(proof["cameraPopupControls"]["f5Customizer"]["booleanClicks"][label]["before"])
            self.assertTrue(proof["cameraPopupControls"]["f5Customizer"]["booleanClicks"][label]["after"])
        self.assertAlmostEqual(1.0, FakeClient.latest.camera_speed, places=2)
        self.assertAlmostEqual(4.0, FakeClient.latest.freelook_distance, places=2)
        self.assertFalse(FakeClient.latest.f5_disable_front)
        self.assertFalse(FakeClient.latest.f5_disable_back)
        self.assertFalse(FakeClient.latest.f5_no_clip)
        self.assertFalse(FakeClient.latest.f5_scroll_enabled)
        self.assertFalse(FakeClient.latest.f5_reset_on_toggle)
        self.assertAlmostEqual(4.0, FakeClient.latest.f5_distance, places=2)
        self.assertEqual("No Armor", proof["hidersNoArmorSelector"]["popup"])
        self.assertEqual(["Target"], proof["hidersNoArmorSelector"]["entries"])
        self.assertEqual(["Off", "Self", "Others", "All"], proof["hidersNoArmorSelector"]["options"])
        self.assertEqual("Off", proof["hidersNoArmorSelector"]["selectorClick"]["before"])
        self.assertEqual("Self", proof["hidersNoArmorSelector"]["selectorClick"]["after"])
        self.assertEqual("Off", FakeClient.latest.no_armor_target)
        self.assertEqual("Player Size", proof["playerSizeSelectorAndNumber"]["popup"])
        self.assertEqual(["Target", "X", "Y", "Z"], proof["playerSizeSelectorAndNumber"]["entries"])
        self.assertEqual(["Self", "Real Players", "All"], proof["playerSizeSelectorAndNumber"]["options"])
        self.assertEqual("Self", proof["playerSizeSelectorAndNumber"]["targetSelectorClick"]["before"])
        self.assertEqual("Real Players", proof["playerSizeSelectorAndNumber"]["targetSelectorClick"]["after"])
        self.assertNotEqual(
            proof["playerSizeSelectorAndNumber"]["xSliderClick"]["before"],
            proof["playerSizeSelectorAndNumber"]["xSliderClick"]["after"],
        )
        self.assertNotEqual(
            proof["playerSizeSelectorAndNumber"]["ySliderClick"]["before"],
            proof["playerSizeSelectorAndNumber"]["ySliderClick"]["after"],
        )
        self.assertNotEqual(
            proof["playerSizeSelectorAndNumber"]["zSliderClick"]["before"],
            proof["playerSizeSelectorAndNumber"]["zSliderClick"]["after"],
        )
        self.assertEqual("Self", FakeClient.latest.player_size_target)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_x, places=2)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_y, places=2)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_z, places=2)
        self.assertEqual("Stalk Player", proof["stalkTargetExtraInput"]["popup"])
        self.assertEqual(["Tracer Color"], proof["stalkTargetExtraInput"]["entries"])
        self.assertEqual(["Target: <none>"], proof["stalkTargetExtraInput"]["extras"])
        self.assertEqual("STALK_TARGET", proof["stalkTargetExtraInput"]["expandedExtra"])
        self.assertEqual("", proof["stalkTargetExtraInput"]["before"])
        self.assertTrue(proof["stalkTargetExtraInput"]["tracerColorChromaClick"]["expandHandled"])
        self.assertTrue(proof["stalkTargetExtraInput"]["tracerColorChromaClick"]["handled"])
        self.assertEqual(False, proof["stalkTargetExtraInput"]["tracerColorChromaClick"]["before"])
        self.assertEqual(True, proof["stalkTargetExtraInput"]["tracerColorChromaClick"]["after"])
        self.assertEqual("FloydVerifierTarget", proof["stalkTargetExtraInput"]["after"])
        self.assertEqual("", FakeClient.latest.stalk_target)
        self.assertEqual("Nick Hider", proof["nickHiderEditNamesExtraInput"]["popup"])
        self.assertEqual("NAME_MAPPINGS", proof["nickHiderEditNamesExtraInput"]["expandedExtra"])
        self.assertEqual("FloydVerifierReal", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertEqual("FloydVerifierFake", proof["nickHiderEditNamesExtraInput"]["fakeName"])
        self.assertEqual("FloydVerifierFake", proof["nickHiderEditNamesExtraInput"]["afterAddValue"])
        self.assertFalse(proof["nickHiderEditNamesExtraInput"]["afterRemoveContains"])
        self.assertNotIn("FloydVerifierReal", FakeClient.latest.nick_name_mappings)
        self.assertEqual("Cape", proof["capeImageCycleAndAction"]["popup"])
        self.assertEqual(["Image", "Open Cape Folder"], proof["capeImageCycleAndAction"]["entries"])
        self.assertTrue(proof["capeImageCycleAndAction"]["optionsContainVerifierPngs"])
        self.assertTrue(proof["capeImageCycleAndAction"]["openFolderHandled"])
        self.assertEqual("zz_floyd_verify_a.png", proof["capeImageCycleAndAction"]["cycleClick"]["before"])
        self.assertEqual("zz_floyd_verify_b.png", proof["capeImageCycleAndAction"]["cycleClick"]["after"])
        self.assertEqual("zz_floyd_verify_a.png", FakeClient.latest.cape_selected)
        self.assertEqual("Cone Hat", proof["coneHatImageCycleAndAction"]["popup"])
        self.assertEqual(
            ["Height", "Radius", "Y Offset", "Rotation", "Spin Speed", "Image", "Open Cone Folder"],
            proof["coneHatImageCycleAndAction"]["entries"],
        )
        self.assertTrue(proof["coneHatImageCycleAndAction"]["optionsContainVerifierPngs"])
        for label in ["Height", "Radius", "Y Offset", "Rotation", "Spin Speed"]:
            self.assertNotEqual(
                proof["coneHatImageCycleAndAction"]["numberClicks"][label]["before"],
                proof["coneHatImageCycleAndAction"]["numberClicks"][label]["after"],
            )
        self.assertTrue(proof["coneHatImageCycleAndAction"]["openFolderHandled"])
        self.assertEqual("zz_floyd_cone_verify_a.png", proof["coneHatImageCycleAndAction"]["cycleClick"]["before"])
        self.assertEqual("zz_floyd_cone_verify_b.png", proof["coneHatImageCycleAndAction"]["cycleClick"]["after"])
        self.assertEqual("zz_floyd_cone_verify_a.png", FakeClient.latest.cone_selected)
        self.assertAlmostEqual(0.9, FakeClient.latest.cone_height, places=2)
        self.assertAlmostEqual(0.45, FakeClient.latest.cone_radius, places=2)
        self.assertAlmostEqual(-0.7, FakeClient.latest.cone_y_offset, places=2)
        self.assertAlmostEqual(0.0, FakeClient.latest.cone_rotation, places=2)
        self.assertAlmostEqual(0.0, FakeClient.latest.cone_spin_speed, places=2)
        self.assertEqual("Custom Skin", proof["customSkinPopupControls"]["popup"])
        self.assertEqual(["Self", "Others", "Skin", "Open Skin Folder"], proof["customSkinPopupControls"]["entries"])
        self.assertTrue(proof["customSkinPopupControls"]["optionsContainVerifierPngs"])
        self.assertTrue(proof["customSkinPopupControls"]["openFolderHandled"])
        self.assertEqual(False, proof["customSkinPopupControls"]["selfToggle"]["before"])
        self.assertEqual(True, proof["customSkinPopupControls"]["selfToggle"]["after"])
        self.assertEqual(False, proof["customSkinPopupControls"]["othersToggle"]["before"])
        self.assertEqual(True, proof["customSkinPopupControls"]["othersToggle"]["after"])
        self.assertEqual("zz_floyd_skin_verify_a.png", proof["customSkinPopupControls"]["cycleClick"]["before"])
        self.assertEqual("zz_floyd_skin_verify_b.png", proof["customSkinPopupControls"]["cycleClick"]["after"])
        self.assertEqual("zz_floyd_skin_verify_a.png", FakeClient.latest.skin_selected)
        self.assertFalse(FakeClient.latest.skin_self)
        self.assertFalse(FakeClient.latest.skin_others)
        self.assertEqual(["TEXT", "BUTTON_BORDER", "GUI_BORDER"], proof["guiStyleColorPicker"]["targets"])
        self.assertTrue(proof["guiStyleColorPicker"]["styleClickHandled"])
        self.assertTrue(proof["guiStyleColorPicker"]["pickerClickHandled"])
        self.assertTrue(proof["guiStyleColorPicker"]["fadeClickHandled"])
        self.assertTrue(proof["guiStyleColorPicker"]["applyClickHandled"])
        self.assertEqual({"chroma": True, "fade": False}, proof["guiStyleColorPicker"]["before"])
        self.assertEqual({"chroma": False, "fade": True}, proof["guiStyleColorPicker"]["after"])
        self.assertEqual({"chroma": True, "fade": False}, proof["guiStyleColorPicker"]["restored"])
        self.assertTrue(FakeClient.latest.gui_text_chroma)
        self.assertFalse(FakeClient.latest.gui_text_fade)
        self.assertTrue(proof["renderPageTimeControls"]["rowsContainExpected"])
        self.assertTrue(proof["renderPageTimeControls"]["entriesContainExpected"])
        self.assertTrue(proof["renderPageTimeControls"]["renderClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["playerEspClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["crosshairClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["xrayClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["opacityClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["reloadClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["mobClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["toggleClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["numberClickHandled"])
        self.assertTrue(proof["renderPageTimeControls"]["borderlessClickHandled"])
        self.assertEqual(
            {
                "playerEspEnabled": False,
                "thirdPersonCrosshair": False,
                "xrayEnabled": False,
                "xrayOpacity": 0.5,
                "mobEnabled": False,
                "timeEnabled": False,
                "timeValue": 50.0,
                "borderlessWindowed": False,
                "windowTitle": "",
            },
            proof["renderPageTimeControls"]["before"],
        )
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["playerEspEnabled"])
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["thirdPersonCrosshair"])
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["xrayEnabled"])
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["mobEnabled"])
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["timeEnabled"])
        self.assertEqual(True, proof["renderPageTimeControls"]["after"]["borderlessWindowed"])
        self.assertNotEqual(0.5, proof["renderPageTimeControls"]["after"]["xrayOpacity"])
        self.assertNotEqual(50.0, proof["renderPageTimeControls"]["after"]["timeValue"])
        self.assertEqual(
            {
                "playerEspEnabled": False,
                "thirdPersonCrosshair": False,
                "xrayEnabled": False,
                "xrayOpacity": 0.5,
                "mobEnabled": False,
                "timeEnabled": False,
                "timeValue": 50.0,
                "borderlessWindowed": False,
                "windowTitle": "",
            },
            proof["renderPageTimeControls"]["restored"],
        )
        self.assertFalse(FakeClient.latest.player_esp_enabled)
        self.assertFalse(FakeClient.latest.third_person_crosshair)
        self.assertFalse(FakeClient.latest.xray_enabled)
        self.assertAlmostEqual(0.5, FakeClient.latest.xray_opacity, places=2)
        self.assertFalse(FakeClient.latest.mob_enabled)
        self.assertFalse(FakeClient.latest.render_custom_time)
        self.assertAlmostEqual(50.0, FakeClient.latest.render_time_value, places=2)
        self.assertFalse(FakeClient.latest.borderless_windowed)
        self.assertTrue(proof["cameraPageControls"]["entriesContainExpected"])
        self.assertEqual(
            {
                "speed": 1.0,
                "disableFront": False,
                "disableBack": False,
                "noClip": False,
                "scrollEnabled": False,
                "resetOnToggle": False,
                "f5Distance": 4.0,
            },
            proof["cameraPageControls"]["before"],
        )
        self.assertEqual(True, proof["cameraPageControls"]["after"]["disableFront"])
        self.assertEqual(True, proof["cameraPageControls"]["after"]["disableBack"])
        self.assertEqual(True, proof["cameraPageControls"]["after"]["noClip"])
        self.assertEqual(True, proof["cameraPageControls"]["after"]["scrollEnabled"])
        self.assertEqual(True, proof["cameraPageControls"]["after"]["resetOnToggle"])
        self.assertNotEqual(1.0, proof["cameraPageControls"]["after"]["speed"])
        self.assertNotEqual(4.0, proof["cameraPageControls"]["after"]["f5Distance"])
        self.assertEqual(
            {
                "speed": 1.0,
                "disableFront": False,
                "disableBack": False,
                "noClip": False,
                "scrollEnabled": False,
                "resetOnToggle": False,
                "f5Distance": 4.0,
            },
            proof["cameraPageControls"]["restored"],
        )
        self.assertAlmostEqual(1.0, FakeClient.latest.camera_speed, places=2)
        self.assertFalse(FakeClient.latest.f5_disable_front)
        self.assertFalse(FakeClient.latest.f5_disable_back)
        self.assertFalse(FakeClient.latest.f5_no_clip)
        self.assertFalse(FakeClient.latest.f5_scroll_enabled)
        self.assertFalse(FakeClient.latest.f5_reset_on_toggle)
        self.assertAlmostEqual(4.0, FakeClient.latest.f5_distance, places=2)
        self.assertTrue(proof["hidersPageControls"]["entriesContainExpected"])
        self.assertEqual(
            {
                "noHurtCamera": False,
                "removeFireOverlay": False,
                "hideEntityFire": False,
                "disableAttachedArrows": False,
                "removeExplosionParticles": False,
                "disableHungerBar": False,
                "hidePotionEffects": False,
                "removeFallingBlocks": False,
                "removeTabPing": False,
                "serverIdHider": False,
                "profileIdHider": False,
                "noArmorMode": "Off",
            },
            proof["hidersPageControls"]["before"],
        )
        self.assertEqual(True, proof["hidersPageControls"]["after"]["noHurtCamera"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["removeFireOverlay"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["hideEntityFire"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["disableAttachedArrows"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["removeExplosionParticles"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["disableHungerBar"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["hidePotionEffects"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["serverIdHider"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["profileIdHider"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["removeFallingBlocks"])
        self.assertEqual(True, proof["hidersPageControls"]["after"]["removeTabPing"])
        self.assertNotEqual("Off", proof["hidersPageControls"]["after"]["noArmorMode"])
        self.assertEqual(
            {
                "noHurtCamera": False,
                "removeFireOverlay": False,
                "hideEntityFire": False,
                "disableAttachedArrows": False,
                "removeExplosionParticles": False,
                "disableHungerBar": False,
                "hidePotionEffects": False,
                "removeFallingBlocks": False,
                "removeTabPing": False,
                "serverIdHider": False,
                "profileIdHider": False,
                "noArmorMode": "Off",
            },
            proof["hidersPageControls"]["restored"],
        )
        self.assertFalse(FakeClient.latest.no_hurt_camera)
        self.assertFalse(FakeClient.latest.remove_fire_overlay)
        self.assertFalse(FakeClient.latest.hide_entity_fire)
        self.assertFalse(FakeClient.latest.disable_attached_arrows)
        self.assertFalse(FakeClient.latest.remove_explosion_particles)
        self.assertFalse(FakeClient.latest.disable_hunger_bar)
        self.assertFalse(FakeClient.latest.hide_potion_effects)
        self.assertFalse(FakeClient.latest.server_id_hider)
        self.assertFalse(FakeClient.latest.profile_id_hider)
        self.assertFalse(FakeClient.latest.remove_falling_blocks)
        self.assertFalse(FakeClient.latest.remove_tab_ping)
        self.assertEqual("Off", FakeClient.latest.no_armor_target)
        self.assertTrue(proof["animationsPageControls"]["entriesContainExpected"])
        self.assertEqual(
            {"enabled": False, "posX": 0.0, "rotateOnlySwing": False, "cancelReEquip": False, "hideHand": False, "classicClick": False},
            proof["animationsPageControls"]["before"],
        )
        self.assertEqual(True, proof["animationsPageControls"]["after"]["enabled"])
        self.assertNotEqual(0.0, proof["animationsPageControls"]["after"]["posX"])
        self.assertEqual(True, proof["animationsPageControls"]["after"]["rotateOnlySwing"])
        self.assertEqual(True, proof["animationsPageControls"]["after"]["cancelReEquip"])
        self.assertEqual(True, proof["animationsPageControls"]["after"]["hideHand"])
        self.assertEqual(True, proof["animationsPageControls"]["after"]["classicClick"])
        self.assertTrue(proof["animationsPageControls"]["rotateOnlySwingClickHandled"])
        self.assertTrue(proof["animationsPageControls"]["cancelClickHandled"])
        self.assertTrue(proof["animationsPageControls"]["hideHandClickHandled"])
        self.assertTrue(proof["animationsPageControls"]["classicClickHandled"])
        self.assertEqual(
            {"enabled": False, "posX": 0.0, "rotateOnlySwing": False, "cancelReEquip": False, "hideHand": False, "classicClick": False},
            proof["animationsPageControls"]["restored"],
        )
        self.assertFalse(FakeClient.latest.animations_enabled)
        self.assertAlmostEqual(0.0, FakeClient.latest.anim_pos_x, places=2)
        self.assertTrue(proof["mobEspPageControls"]["entriesContainExpected"])
        self.assertEqual(
            {"tracers": False, "highlight": "Outline", "starMobs": False, "defaultChroma": False, "stalkChroma": False},
            proof["mobEspPageControls"]["before"],
        )
        self.assertEqual(True, proof["mobEspPageControls"]["after"]["tracers"])
        self.assertEqual("Box", proof["mobEspPageControls"]["after"]["highlight"])
        self.assertEqual(True, proof["mobEspPageControls"]["after"]["starMobs"])
        self.assertEqual(True, proof["mobEspPageControls"]["after"]["defaultChroma"])
        self.assertEqual(True, proof["mobEspPageControls"]["after"]["stalkChroma"])
        self.assertTrue(proof["mobEspPageControls"]["highlightClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["defaultColorClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["defaultChromaClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["defaultApplyClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["tracerColorClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["tracerChromaClickHandled"])
        self.assertTrue(proof["mobEspPageControls"]["tracerApplyClickHandled"])
        self.assertEqual("MOB_ESP_FILTERS", proof["mobEspPageControls"]["filtersPage"])
        self.assertEqual(
            {"tracers": False, "highlight": "Outline", "starMobs": False, "defaultChroma": False, "stalkChroma": False},
            proof["mobEspPageControls"]["restored"],
        )
        self.assertFalse(FakeClient.latest.mob_tracers)
        self.assertEqual("Outline", FakeClient.latest.mob_highlight)
        self.assertFalse(FakeClient.latest.mob_star_mobs)
        self.assertFalse(FakeClient.latest.mob_default_chroma)
        self.assertFalse(FakeClient.latest.stalk_chroma)
        self.assertTrue(proof["mobEspFiltersPageControls"]["entriesContainAddName"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["addNameClickHandled"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["typeHandled"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["colorClickHandled"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["chromaClickHandled"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["removeClickHandled"])
        self.assertEqual("Add Mob Name Filter", proof["mobEspFiltersPageControls"]["editor"])
        self.assertTrue(proof["mobEspFiltersPageControls"]["afterAddContains"])
        self.assertFalse(proof["mobEspFiltersPageControls"]["afterRemoveContains"])
        self.assertNotIn("FloydPageMob", FakeClient.latest.mob_name_filters)
        self.assertTrue(proof["cosmeticPageControls"]["entriesContainExpected"])
        self.assertEqual(
            {"customSkin": False, "cape": False, "cone": False, "target": "Self", "scaleX": 1.0, "scaleY": 1.0, "scaleZ": 1.0},
            proof["cosmeticPageControls"]["before"],
        )
        self.assertEqual(True, proof["cosmeticPageControls"]["after"]["customSkin"])
        self.assertEqual(True, proof["cosmeticPageControls"]["after"]["cape"])
        self.assertEqual(True, proof["cosmeticPageControls"]["after"]["cone"])
        self.assertNotEqual("Self", proof["cosmeticPageControls"]["after"]["target"])
        self.assertNotEqual(1.0, proof["cosmeticPageControls"]["after"]["scaleX"])
        self.assertNotEqual(1.0, proof["cosmeticPageControls"]["after"]["scaleY"])
        self.assertNotEqual(1.0, proof["cosmeticPageControls"]["after"]["scaleZ"])
        self.assertEqual(
            {"customSkin": False, "cape": False, "cone": False, "target": "Self", "scaleX": 1.0, "scaleY": 1.0, "scaleZ": 1.0},
            proof["cosmeticPageControls"]["restored"],
        )
        self.assertFalse(FakeClient.latest.cosmetic_custom_skin)
        self.assertFalse(FakeClient.latest.cosmetic_cape)
        self.assertFalse(FakeClient.latest.cosmetic_cone)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_x, places=2)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_y, places=2)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_z, places=2)
        self.assertTrue(proof["skinPageControls"]["entriesContainExpected"])
        self.assertTrue(proof["skinPageControls"]["availableContainVerifierPngs"])
        self.assertEqual({"customSkin": False, "self": False, "others": False, "selected": "zz_floyd_skin_verify_a.png"}, proof["skinPageControls"]["before"])
        self.assertEqual(True, proof["skinPageControls"]["after"]["customSkin"])
        self.assertEqual(True, proof["skinPageControls"]["after"]["self"])
        self.assertEqual(True, proof["skinPageControls"]["after"]["others"])
        self.assertEqual("zz_floyd_skin_verify_b.png", proof["skinPageControls"]["after"]["selected"])
        self.assertEqual({"customSkin": False, "self": False, "others": False, "selected": "zz_floyd_skin_verify_a.png"}, proof["skinPageControls"]["restored"])
        self.assertEqual("zz_floyd_skin_verify_a.png", FakeClient.latest.skin_selected)
        self.assertFalse(FakeClient.latest.skin_self)
        self.assertFalse(FakeClient.latest.skin_others)
        self.assertTrue(proof["capePageControls"]["buttonsPresent"])
        self.assertTrue(proof["capePageControls"]["availableContainVerifierPngs"])
        self.assertEqual({"selected": "zz_floyd_verify_a.png"}, proof["capePageControls"]["before"])
        self.assertEqual({"selected": "zz_floyd_verify_b.png"}, proof["capePageControls"]["afterNext"])
        self.assertEqual({"selected": "zz_floyd_verify_a.png"}, proof["capePageControls"]["afterPrevious"])
        self.assertEqual({"selected": "zz_floyd_verify_a.png"}, proof["capePageControls"]["restored"])
        self.assertEqual("zz_floyd_verify_a.png", FakeClient.latest.cape_selected)
        self.assertTrue(proof["coneHatPageControls"]["controlsPresent"])
        self.assertTrue(proof["coneHatPageControls"]["availableContainVerifierPngs"])
        self.assertEqual({"selected": "zz_floyd_cone_verify_a.png", "height": 0.9, "radius": 0.45, "yOffset": -0.7, "rotation": 0.0, "spinSpeed": 0.0}, proof["coneHatPageControls"]["before"])
        self.assertEqual("zz_floyd_cone_verify_b.png", proof["coneHatPageControls"]["after"]["selected"])
        self.assertNotEqual(0.9, proof["coneHatPageControls"]["after"]["height"])
        self.assertNotEqual(0.45, proof["coneHatPageControls"]["after"]["radius"])
        self.assertNotEqual(-0.7, proof["coneHatPageControls"]["after"]["yOffset"])
        self.assertNotEqual(0.0, proof["coneHatPageControls"]["after"]["rotation"])
        self.assertNotEqual(0.0, proof["coneHatPageControls"]["after"]["spinSpeed"])
        self.assertEqual({"selected": "zz_floyd_cone_verify_a.png", "height": 0.9, "radius": 0.45, "yOffset": -0.7, "rotation": 0.0, "spinSpeed": 0.0}, proof["coneHatPageControls"]["restored"])
        self.assertEqual("zz_floyd_cone_verify_a.png", FakeClient.latest.cone_selected)
        self.assertAlmostEqual(0.9, FakeClient.latest.cone_height, places=2)
        self.assertAlmostEqual(0.45, FakeClient.latest.cone_radius, places=2)
        self.assertAlmostEqual(-0.7, FakeClient.latest.cone_y_offset, places=2)
        self.assertAlmostEqual(0.0, FakeClient.latest.cone_rotation, places=2)
        self.assertAlmostEqual(0.0, FakeClient.latest.cone_spin_speed, places=2)
        self.assertTrue(proof["playerSizePageControls"]["rowsContainExpected"])
        self.assertEqual({"enabled": False, "target": "Self", "scaleX": 1.0, "scaleY": 1.0, "scaleZ": 1.0}, proof["playerSizePageControls"]["before"])
        self.assertEqual(True, proof["playerSizePageControls"]["after"]["enabled"])
        self.assertNotEqual("Self", proof["playerSizePageControls"]["after"]["target"])
        self.assertNotEqual(1.0, proof["playerSizePageControls"]["after"]["scaleX"])
        self.assertNotEqual(1.0, proof["playerSizePageControls"]["after"]["scaleY"])
        self.assertNotEqual(1.0, proof["playerSizePageControls"]["after"]["scaleZ"])
        self.assertTrue(proof["playerSizePageControls"]["zClickHandled"])
        self.assertEqual({"enabled": False, "target": "Self", "scaleX": 1.0, "scaleY": 1.0, "scaleZ": 1.0}, proof["playerSizePageControls"]["restored"])
        self.assertFalse(FakeClient.latest.player_size_enabled)
        self.assertEqual("Self", FakeClient.latest.player_size_target)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_x, places=2)
        self.assertAlmostEqual(1.0, FakeClient.latest.player_scale_y, places=2)
        self.assertTrue(proof["nameMappingsPageControls"]["entriesContainAddManual"])
        self.assertTrue(proof["nameMappingsPageControls"]["addClickHandled"])
        self.assertTrue(proof["nameMappingsPageControls"]["typeRealHandled"])
        self.assertTrue(proof["nameMappingsPageControls"]["typeFakeHandled"])
        self.assertTrue(proof["nameMappingsPageControls"]["revealClickHandled"])
        self.assertTrue(proof["nameMappingsPageControls"]["removeClickHandled"])
        self.assertEqual("Map Real Name", proof["nameMappingsPageControls"]["realEditor"])
        self.assertEqual("Fake Name for FloydPageReal", proof["nameMappingsPageControls"]["fakeEditor"])
        self.assertEqual("FloydPageFake", proof["nameMappingsPageControls"]["afterAddValue"])
        self.assertFalse(proof["nameMappingsPageControls"]["afterRemoveContains"])
        self.assertNotIn("FloydPageReal", FakeClient.latest.nick_name_mappings)
        self.assertEqual("Inventory HUD", proof["hudEditLayoutExtra"]["inventoryHud"]["popup"])
        self.assertEqual(["Edit Layout"], proof["hudEditLayoutExtra"]["inventoryHud"]["extras"])
        self.assertEqual("gg.floyd.clickgui.HudManager", proof["hudEditLayoutExtra"]["inventoryHud"]["screen"])
        self.assertEqual("HUD Manager", proof["hudEditLayoutExtra"]["inventoryHud"]["screenTitle"])
        self.assertEqual("Custom Scoreboard", proof["hudEditLayoutExtra"]["customScoreboard"]["popup"])
        self.assertEqual(["Edit Layout"], proof["hudEditLayoutExtra"]["customScoreboard"]["extras"])
        self.assertEqual("gg.floyd.clickgui.HudManager", proof["hudEditLayoutExtra"]["customScoreboard"]["screen"])
        self.assertEqual("HUD Manager", proof["hudEditLayoutExtra"]["customScoreboard"]["screenTitle"])

    def test_rejects_mob_right_click_toggle_regression(self) -> None:
        client = FakeClient(toggle_mob_on_right_click=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Mob ESP right click must not toggle enabled state", str(raised.exception))

    def test_rejects_missing_xray_popup_controls(self) -> None:
        client = FakeClient(omit_xray_extra=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("X-Ray popup extras expected ['Edit Blocks']", str(raised.exception))

    def test_rejects_popup_toggle_regression(self) -> None:
        client = FakeClient(ignore_popup_toggle=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Mob ESP Tracers popup click did not toggle value", str(raised.exception))

    def test_rejects_slider_regression(self) -> None:
        client = FakeClient(ignore_slider=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("X-Ray Opacity slider click did not change value", str(raised.exception))

    def test_a_failed_check_puts_back_what_it_changed(self) -> None:
        # X-Ray gets switched on before its Opacity slider check fails; Render was collapsed until the
        # verifier expanded it to reach the X-Ray row.
        client = FakeClient(ignore_slider=True, collapsed_panels=("Render",))
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)
        self.assertIn("X-Ray Opacity slider click did not change value", str(raised.exception))
        self.assertFalse(client.xray_enabled)
        self.assertAlmostEqual(0.5, client.xray_opacity, places=2)
        self.assertEqual({"Render"}, client.collapsed_panels)

        # Mob ESP Tracers gets switched on before the chroma check fails.
        client = FakeClient(ignore_color_chroma=True)
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)
        self.assertIn("Mob ESP Default ESP Color chroma click did not toggle value", str(raised.exception))
        self.assertFalse(client.mob_tracers)
        self.assertFalse(client.mob_enabled)

    def test_reaches_rows_in_collapsed_panels_and_collapses_them_again(self) -> None:
        client = FakeClient(collapsed_panels=("Render", "Cosmetic"))

        self.verifier.verify_legacy_clickgui(client)

        self.assertEqual({"Render", "Cosmetic"}, client.collapsed_panels)
        self.assertEqual(["Render", "Cosmetic", "Render", "Cosmetic"], client.panel_toggles)

    def test_rejects_an_x_ray_state_without_its_enabled_flag(self) -> None:
        client = FakeClient()
        production_state = client.state

        def stale_state() -> dict[str, Any]:
            state = production_state()
            xray = state["render"]["xray"]
            xray["xrayEnabled"] = xray.pop("enabled")
            return state

        client.state = stale_state  # type: ignore[method-assign]
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("X-Ray state expected enabled boolean", str(raised.exception))

    def test_rejects_xray_edit_blocks_regression(self) -> None:
        client = FakeClient(ignore_xray_block_add=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("X-Ray Edit Blocks add expected", str(raised.exception))

    def test_rejects_xray_page_regression(self) -> None:
        client = FakeClient(ignore_xray_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("X-Ray page remove expected", str(raised.exception))

    def test_rejects_color_chroma_regression(self) -> None:
        client = FakeClient(ignore_color_chroma=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Mob ESP Default ESP Color chroma click did not toggle value", str(raised.exception))

    def test_rejects_mob_edit_filters_regression(self) -> None:
        client = FakeClient(ignore_mob_filter_add=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Mob ESP Edit Filters add expected", str(raised.exception))

    def test_rejects_string_edit_regression(self) -> None:
        client = FakeClient(ignore_string_edit=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Instance Title edit expected", str(raised.exception))

    def test_rejects_camera_slider_regression(self) -> None:
        client = FakeClient(ignore_camera_slider=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Freecam Speed slider click did not change value", str(raised.exception))

    def test_rejects_selector_regression(self) -> None:
        client = FakeClient(ignore_selector=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("No Armor Target selector click did not change value", str(raised.exception))

    def test_rejects_player_size_slider_regression(self) -> None:
        client = FakeClient(ignore_player_size_slider=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Player Size X slider click did not change value", str(raised.exception))

    def test_rejects_stalk_target_extra_input_regression(self) -> None:
        client = FakeClient(ignore_stalk_target_input=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Stalk Player Target input expected", str(raised.exception))

    def test_rejects_nick_hider_edit_names_regression(self) -> None:
        client = FakeClient(ignore_name_mapping_save=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Nick Hider Edit Names add expected", str(raised.exception))

    def test_rejects_hud_edit_layout_regression(self) -> None:
        client = FakeClient(ignore_hud_layout=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Inventory HUD Edit Layout expected HudManager screen", str(raised.exception))

    def test_rejects_cape_image_cycle_regression(self) -> None:
        client = FakeClient(ignore_cape_cycle=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cape Image cycle click did not change value", str(raised.exception))

    def test_rejects_cone_hat_image_cycle_regression(self) -> None:
        client = FakeClient(ignore_cone_cycle=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cone Hat Image cycle click did not change value", str(raised.exception))

    def test_rejects_custom_skin_cycle_regression(self) -> None:
        client = FakeClient(ignore_skin_cycle=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Custom Skin Skin cycle click did not change value", str(raised.exception))

    def test_rejects_custom_skin_toggle_regression(self) -> None:
        client = FakeClient(ignore_skin_toggle=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Custom Skin Self popup click did not toggle value", str(raised.exception))

    def test_rejects_gui_style_fade_regression(self) -> None:
        client = FakeClient(ignore_gui_style_fade=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("GUI Style Button Text Fade did not toggle value", str(raised.exception))

    def test_rejects_render_page_time_regression(self) -> None:
        client = FakeClient(ignore_render_page_time=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Render Time Changer row did not toggle value", str(raised.exception))

    def test_rejects_cosmetic_page_regression(self) -> None:
        client = FakeClient(ignore_cosmetic_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cosmetic Custom Skin row did not toggle value", str(raised.exception))

    def test_rejects_camera_page_regression(self) -> None:
        client = FakeClient(ignore_camera_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Camera Disable Front row did not toggle value", str(raised.exception))

    def test_rejects_hiders_page_regression(self) -> None:
        client = FakeClient(ignore_hiders_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Hiders No Hurt Camera row did not toggle value", str(raised.exception))

    def test_rejects_animations_page_regression(self) -> None:
        client = FakeClient(ignore_animations_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Animations module row did not toggle value", str(raised.exception))

    def test_rejects_mob_esp_page_regression(self) -> None:
        client = FakeClient(ignore_mob_esp_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Mob ESP Tracers page row did not toggle value", str(raised.exception))

    def test_rejects_skin_page_regression(self) -> None:
        client = FakeClient(ignore_skin_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Skin Custom Skin page row did not toggle value", str(raised.exception))

    def test_rejects_cape_page_regression(self) -> None:
        client = FakeClient(ignore_cape_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cape page Next click did not change value", str(raised.exception))

    def test_rejects_cone_hat_page_regression(self) -> None:
        client = FakeClient(ignore_cone_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cone Hat page Height slider did not change value", str(raised.exception))

    def test_rejects_player_size_page_regression(self) -> None:
        client = FakeClient(ignore_player_size_page=True)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Player Size page module toggle did not change value", str(raised.exception))

    def test_opens_the_legacy_gui_through_its_own_screen_routes(self) -> None:
        self.verifier.verify_legacy_clickgui(FakeClient())

        requests = FakeClient.latest.screen_requests
        self.assertIn("legacyhub", requests)
        self.assertIn("legacybrowser", requests)
        self.assertNotIn("floyd", requests)

    def test_rejects_a_client_whose_floyd_route_was_mocked_to_the_legacy_gui(self) -> None:
        # The old fake answered /screen floyd with the legacy hub; the real bridge opens the
        # settings screen there and only reaches the legacy GUI through legacyhub/legacybrowser.
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(OldFloydRouteClient())

        self.assertIn("Expected legacy GUI screen gg.floyd.clickgui.LegacyFloydClickGUI", str(raised.exception))

    def test_rejects_id_hiders_left_on_the_render_page(self) -> None:
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(IdHidersOnRenderClient())

        self.assertIn("Render page still lists the ID hiders", str(raised.exception))

    def test_rejects_a_hiders_page_without_the_id_hiders(self) -> None:
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(IdHidersMissingFromHidersClient())

        self.assertIn("Could not find Hiders page entry TOGGLE/Server ID Hider", str(raised.exception))

    def test_a_failed_hiders_page_check_leaves_every_hiders_setting_off(self) -> None:
        # The page check toggles the nine Hiders switches before it fails on the missing ID hiders.
        client = IdHidersMissingFromHidersClient()

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Could not find Hiders page entry TOGGLE/Server ID Hider", str(raised.exception))
        self.assertEqual(
            {
                "no_hurt_camera": False, "remove_fire_overlay": False, "hide_entity_fire": False,
                "disable_attached_arrows": False, "remove_explosion_particles": False, "disable_hunger_bar": False,
                "hide_potion_effects": False, "remove_falling_blocks": False, "remove_tab_ping": False,
            },
            {name: getattr(client, name) for name in (
                "no_hurt_camera", "remove_fire_overlay", "hide_entity_fire", "disable_attached_arrows",
                "remove_explosion_particles", "disable_hunger_bar", "hide_potion_effects", "remove_falling_blocks",
                "remove_tab_ping",
            )},
        )
        self.assertFalse(client.server_id_hider)
        self.assertFalse(client.profile_id_hider)
        self.assertEqual("Off", client.no_armor_target)

    def test_x_ray_checks_keep_a_barrier_the_user_already_listed(self) -> None:
        client = FakeClient()
        client.xray_opaque_blocks = ["minecraft:barrier", "minecraft:glass"]

        self.verifier.verify_legacy_clickgui(client)

        self.assertEqual(["minecraft:barrier", "minecraft:glass"], sorted(client.xray_opaque_blocks))

    def test_a_later_failed_check_still_gives_back_the_listed_barrier(self) -> None:
        # Both X-Ray checks take the listed barrier out to prepare; the Hiders page check fails after them.
        client = FakeClient(ignore_hiders_page=True)
        client.xray_opaque_blocks = ["minecraft:barrier", "minecraft:glass"]

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Hiders", str(raised.exception))
        self.assertEqual(["minecraft:barrier", "minecraft:glass"], sorted(client.xray_opaque_blocks))

    def test_a_failed_f5_check_gives_back_the_freelook_distance_it_changed(self) -> None:
        # The Freelook popup check moves Distance from 4.0 before the F5 Camera Distance check fails.
        client = FakeClient()
        client.ignore_f5_distance = True

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("F5 Camera Distance slider click did not change value", str(raised.exception))
        self.assertAlmostEqual(4.0, client.freelook_distance, places=2)

    def test_checks_use_names_the_user_has_no_entry_for_and_leave_their_entries_alone(self) -> None:
        # Taking a listed filter or mapping out and putting it back would lose its color, chroma flag or place.
        client = FakeClient()
        client.user_entries = {"FloydVerifierMob", "FloydPageMob", "FloydVerifierReal", "FloydPageReal"}
        client.mob_name_filters = ["FloydPageMob", "FloydVerifierMob"]
        client.nick_name_mappings = {"FloydVerifierReal": "UserFake", "FloydPageReal": "UserPageFake"}

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("FloydVerifierMob2", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierReal2", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertEqual(
            {"FloydVerifierMob2", "FloydPageMob2", "FloydVerifierReal2", "FloydPageReal2"}, set(client.removed_entries)
        )
        self.assertEqual(["FloydPageMob", "FloydVerifierMob"], client.mob_name_filters)
        self.assertEqual({"FloydVerifierReal": "UserFake", "FloydPageReal": "UserPageFake"}, client.nick_name_mappings)

    def test_removes_the_suffixed_filter_and_mapping_rows_that_are_out_of_view(self) -> None:
        # Twelve earlier entries and the user's own verifier-named one push the new FloydVerifierMob2 and
        # FloydVerifierReal2 rows out of the popup's visible rows, so both are reached by filtering to them.
        earlier = [f"Aa{number:02d}" for number in range(12)]
        client = FakeClient()
        client.mob_long_list = True
        client.mapping_long_list = True
        client.user_entries = {"FloydVerifierMob", "FloydVerifierReal"}
        client.mob_name_filters = sorted([*earlier, "FloydVerifierMob"], key=str.lower)
        client.nick_name_mappings = {**{name: "Fake" for name in earlier}, "FloydVerifierReal": "UserFake"}
        original_filters = list(client.mob_name_filters)
        original_mappings = dict(client.nick_name_mappings)

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("FloydVerifierMob2", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierReal2", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertIn("FloydVerifierMob2", client.removed_entries)
        self.assertIn("FloydVerifierReal2", client.removed_entries)
        self.assertEqual(original_filters, client.mob_name_filters)
        self.assertEqual(original_mappings, client.nick_name_mappings)

    def test_rollback_removes_the_suffixed_filter_and_mapping_rows_that_are_out_of_view(self) -> None:
        # The checks' own remove clicks are ignored, so only the rollback can take the rows out.
        for ignore in ("ignore_mob_remove", "ignore_nick_remove"):
            with self.subTest(ignore=ignore):
                client = FakeClient()
                client.mob_long_list = True
                client.mapping_long_list = True
                client.user_entries = {"FloydVerifierMob", "FloydVerifierReal"}
                client.mob_name_filters = ["FloydVerifierMob"]
                client.nick_name_mappings = {"FloydVerifierReal": "UserFake"}
                setattr(client, ignore, 1)

                with self.assertRaises(SystemExit) as raised:
                    self.verifier.verify_legacy_clickgui(client)

                self.assertIn("remove expected", str(raised.exception))
                self.assertEqual(["FloydVerifierMob"], client.mob_name_filters)
                self.assertEqual({"FloydVerifierReal": "UserFake"}, client.nick_name_mappings)

    def test_names_the_temporary_filter_and_mapping_so_that_no_entry_contains_it(self) -> None:
        # Nineteen entries have FloydVerifierMob2 / FloydVerifierReal2 inside them and sort before it, so filtering
        # to either name would list the row past the popup's twelve visible rows.
        client = FakeClient()
        client.mob_long_list = True
        client.mapping_long_list = True
        client.user_entries = {"FloydVerifierMob", "FloydVerifierReal"}
        client.mob_name_filters = sorted(
            [f"Aa{number:02d}FloydVerifierMob2" for number in range(19)] + ["FloydVerifierMob"], key=str.lower
        )
        client.nick_name_mappings = {
            **{f"Aa{number:02d}FloydVerifierReal2": "Fake" for number in range(19)},
            "FloydVerifierReal": "UserFake",
        }
        original_filters = list(client.mob_name_filters)
        original_mappings = dict(client.nick_name_mappings)

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertNotIn("FloydVerifierMob2", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierMob3", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierReal3", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertEqual(original_filters, client.mob_name_filters)
        self.assertEqual(original_mappings, client.nick_name_mappings)

    def test_counts_a_name_the_client_equals_ignoring_case_as_taken(self) -> None:
        # The client upper-cases and then lower-cases each character: ı and İ match i, ſ matches s, K matches k.
        for base, taken, expected in (
            ("FloydVerifierReal", ["FloydVerıfierReal"], "FloydVerifierReal2"),
            ("FloydVerifierReal", ["FLOYDVERİFİERREAL"], "FloydVerifierReal2"),
            ("FloydVerifierReal", ["xFloydVerıfierRealx", "FloydVerıfierReal2"], "FloydVerifierReal3"),
            ("FloydVerifierReal", ["FloydVerifierRéal"], "FloydVerifierReal"),
            ("Kiss", ["\u212aiſſ"], "Kiss2"),
        ):
            with self.subTest(taken=taken):
                self.assertEqual(expected, self.verifier.unused_name(base, taken))

    def test_leaves_the_users_dotless_i_filter_and_mapping_alone(self) -> None:
        # To the client FloydVerıfierMob and FloydVerıfierReal (dotless ı) equal FloydVerifierMob and FloydVerifierReal,
        # and taking out a row by either of those names takes out the user's.
        client = FakeClient()
        client.mob_name_filters = ["FloydVerıfierMob"]
        client.nick_name_mappings = {"FloydVerıfierReal": "UserFake"}

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("FloydVerifierMob2", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierReal2", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertNotIn("FloydVerıfierMob", client.removed_entries)
        self.assertNotIn("FloydVerıfierReal", client.removed_entries)
        self.assertEqual(["FloydVerıfierMob"], client.mob_name_filters)
        self.assertEqual({"FloydVerıfierReal": "UserFake"}, client.nick_name_mappings)

    def test_leaves_no_temporary_row_beside_nineteen_dotless_i_names_that_contain_its_name(self) -> None:
        # Nineteen entries sort first and, to the client, contain FloydVerifierMob / FloydVerifierReal, so filtering the
        # popup to either name would list the verifier's own row past the twelve rows the popup shows.
        client = FakeClient()
        client.mob_long_list = True
        client.mapping_long_list = True
        client.mob_name_filters = sorted(
            [f"Aa{number:02d}FloydVerıfierMob" for number in range(19)] + ["FloydVerıfierMob"], key=str.lower
        )
        client.nick_name_mappings = {
            **{f"Aa{number:02d}FloydVerıfierReal": "Fake" for number in range(19)},
            "FloydVerıfierReal": "UserFake",
        }
        original_filters = list(client.mob_name_filters)
        original_mappings = dict(client.nick_name_mappings)

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("FloydVerifierMob2", proof["mobEspEditFiltersExtraInput"]["name"])
        self.assertEqual("FloydVerifierReal2", proof["nickHiderEditNamesExtraInput"]["realName"])
        self.assertEqual(original_filters, client.mob_name_filters)
        self.assertEqual(original_mappings, client.nick_name_mappings)
        self.assertEqual([], [name for name in client.removed_entries if name in original_filters or name in original_mappings])

    def test_dedicated_pages_scroll_to_their_own_rows_past_nineteen_earlier_entries(self) -> None:
        # Nineteen filters and mappings sort before FloydPageMob and FloydPageReal, so the Mob ESP Filters and Name
        # Mappings pages give those rows only once the wheel has scrolled to them, and the color picker the Color click
        # opens under its row is further down still.
        earlier = [f"Aa{number:02d}" for number in range(19)]
        client = FakeClient()
        client.mob_name_filters = list(earlier)
        client.nick_name_mappings = {name: "Fake" for name in earlier}
        wheel_pages: list[str] = []
        post = client.post

        def recording_post(path: str, payload: dict[str, Any]) -> dict[str, Any]:
            if payload.get("event") == "scroll":
                wheel_pages.append(client.page)
            return post(path, payload)

        client.post = recording_post  # type: ignore[method-assign]

        proof = self.verifier.verify_legacy_clickgui(client)

        filters_page = proof["mobEspFiltersPageControls"]
        mappings_page = proof["nameMappingsPageControls"]
        self.assertEqual({"key": "FloydPageMob", "isName": True}, filters_page["expandedColor"])
        self.assertTrue(filters_page["chromaClickHandled"])
        self.assertTrue(filters_page["removeClickHandled"])
        self.assertFalse(filters_page["afterRemoveContains"])
        self.assertTrue(mappings_page["revealClickHandled"])
        self.assertTrue(mappings_page["removeClickHandled"])
        self.assertFalse(mappings_page["afterRemoveContains"])
        self.assertIn("MOB_ESP_FILTERS", wheel_pages)
        self.assertIn("NAME_MAPPINGS", wheel_pages)
        self.assertEqual(earlier, client.mob_name_filters)
        self.assertEqual({name: "Fake" for name in earlier}, client.nick_name_mappings)
        self.assertEqual({"FloydPageMob", "FloydPageReal"}, set(client.removed_entries) - {"FloydVerifierMob", "FloydVerifierReal"})

    def test_scrolls_a_page_row_the_list_cuts_off_wholly_into_view_before_clicking_it(self) -> None:
        # The row's top is in the list area and its bottom below it: its middle is outside the list.
        client = ListPageClient(row_top=90, scroll=0, max_scroll=120)

        entry = self.verifier.reveal_name_mapping_page_entry(client, client.get("/state"), "REMOVE", real_name="Target")

        self.assertEqual([-1], client.wheel)
        self.assertEqual({"left": 260, "top": 130, "right": 280, "bottom": 150}, entry["bounds"])

    def test_turns_the_wheel_back_up_to_a_page_row_the_list_was_scrolled_past(self) -> None:
        client = ListPageClient(row_top=0, scroll=120, max_scroll=120)

        entry = self.verifier.reveal_name_mapping_page_entry(client, client.get("/state"), "REMOVE", real_name="Target")

        self.assertEqual([-1, 1, 1], client.wheel)
        self.assertEqual(100, entry["bounds"]["top"])

    @staticmethod
    def compact_xray_page() -> CompactListPageClient:
        return CompactListPageClient("xrayEditor", {"left": 47, "top": 22, "right": 379, "bottom": 262}, 4, 20, lambda index, y: [
            {"blockId": f"minecraft:block_{index:02d}", "add": False, "bounds": {"left": 359, "top": y + 2, "right": 377, "bottom": y + 18}},
        ])

    def test_clicks_page_rows_only_where_a_compact_screen_shows_them(self) -> None:
        # 70 entries on a 427x240 screen (854x480 at GUI scale 2). Each page's list area runs past the screen's bottom
        # edge, and at scroll 0 the row is in it but below the screen: the X-Ray remove button spans y=228-244, the
        # Mob ESP filter's color square is centred at y=260 and the mapping's name at y=247.5.
        mob_page = CompactListPageClient("mobFilterEditor", {"left": 37, "top": 22, "right": 389, "bottom": 282}, 48, 20, lambda index, y: [
            {"kind": "REMOVE_NAME", "key": f"Mob{index:02d}", "bounds": {"left": 369, "top": y + 2, "right": 387, "bottom": y + 18}},
            {"kind": "COLOR", "key": f"Mob{index:02d}", "bounds": {"left": 59, "top": y + 5, "right": 69, "bottom": y + 15}},
        ])
        mapping_page = CompactListPageClient("nameMappingEditor", {"left": 41, "top": 22, "right": 385, "bottom": 266}, 38, 18, lambda index, y: [
            {"kind": "REMOVE", "realName": f"Real{index:02d}", "bounds": {"left": 367, "top": y + 1, "right": 381, "bottom": y + 15}},
            {"kind": "REVEAL", "realName": f"Real{index:02d}", "bounds": {"left": 55, "top": y + 3, "right": 363, "bottom": y + 12}},
        ])
        pages: dict[str, tuple[CompactListPageClient, Callable[[Any, dict[str, Any]], dict[str, Any]], dict[str, int]]] = {
            "X-Ray remove": (
                self.compact_xray_page(),
                lambda client, state: self.verifier.reveal_xray_page_entry(client, state, "minecraft:block_10", add=False),
                {"left": 359, "top": 228, "right": 377, "bottom": 244},
            ),
            "Mob ESP COLOR": (
                mob_page,
                lambda client, state: self.verifier.reveal_mob_filter_page_entry(client, state, "COLOR", key="Mob09"),
                {"left": 59, "top": 255, "right": 69, "bottom": 265},
            ),
            "Name Mappings REVEAL": (
                mapping_page,
                lambda client, state: self.verifier.reveal_name_mapping_page_entry(client, state, "REVEAL", real_name="Real10"),
                {"left": 55, "top": 243, "right": 363, "bottom": 252},
            ),
        }
        for page, (client, reveal, below_the_screen) in pages.items():
            with self.subTest(page=page):
                self.assertIn(below_the_screen, [entry["bounds"] for entry in client.get("/state")["legacyGui"][client.editor]["entries"]])

                entry = reveal(client, client.get("/state"))
                client.post("/mouse", self.verifier.mouse_payload(entry["bounds"], button=0))

                self.assertGreater(client.wheel_turns, 0)
                self.assertGreaterEqual(entry["bounds"]["top"], 0)
                self.assertLessEqual(entry["bounds"]["bottom"], 240)

    def test_reports_a_page_row_the_wheel_cannot_bring_onto_a_compact_screen(self) -> None:
        # The list scrolls only until its last row reaches the bottom of its list area, below the screen's edge, so
        # the last X-Ray block never reaches the screen.
        client = self.compact_xray_page()

        with self.assertRaises(SystemExit) as raised:
            self.verifier.reveal_xray_page_entry(client, client.get("/state"), "minecraft:block_69", add=False)

        self.assertIn("Could not find X-Ray page entry 'minecraft:block_69'", str(raised.exception))

    def test_compact_page_bridge_lets_a_drag_or_release_leave_the_screen(self) -> None:
        # The bridge checks only presses and wheel turns: a drag or release on the right edge or below the screen
        # reaches the page.
        client = self.compact_xray_page()

        for event in ("drag", "up", "release"):
            for x, y in ((427, 100), (209, 260)):
                with self.subTest(event=event, x=x, y=y):
                    result = client.post("/mouse", {"event": event, "x": x, "y": y, "coordinateSpace": "gui", "button": 0})

                    self.assertEqual({"ok": True, "handled": True}, result)

    def test_compact_page_bridge_scales_window_pixels_to_the_gui_before_checking_a_click(self) -> None:
        # At GUI scale 2, window pixel (853, 479) is GUI point (426.5, 239.5), on the screen's last pixel.
        client = self.compact_xray_page()

        self.assertEqual({"ok": True, "handled": True}, client.post("/mouse", {"event": "click", "x": 853, "y": 479, "button": 0}))

    def test_compact_page_bridge_refuses_a_click_past_the_window_edge_as_the_bridge_answers(self) -> None:
        # Window pixel (854, 480) is GUI point (427, 240), just past the screen's right and bottom edges.
        client = self.compact_xray_page()

        with self.assertRaises(SystemExit) as raised:
            client.post("/mouse", {"event": "click", "x": 854, "y": 480, "button": 0})

        prefix = "POST /mouse failed with HTTP 400: "
        self.assertTrue(str(raised.exception).startswith(prefix), str(raised.exception))
        self.assertEqual({"ok": False, "error": "point_off_screen"}, json.loads(str(raised.exception)[len(prefix):]))

    def test_compact_page_bridge_turns_the_list_for_a_wheel_event_as_for_a_scroll(self) -> None:
        scrolled, wheeled = self.compact_xray_page(), self.compact_xray_page()

        scrolled.post("/mouse", {"event": "scroll", "x": 209, "y": 120, "coordinateSpace": "gui", "verticalAmount": -1})
        wheeled.post("/mouse", {"event": "wheel", "x": 209, "y": 120, "coordinateSpace": "gui", "verticalAmount": -1})

        self.assertEqual(60, wheeled.scroll)
        self.assertEqual(1, wheeled.wheel_turns)
        self.assertEqual(scrolled.get("/state"), wheeled.get("/state"))

    def test_puts_back_an_empty_saved_cape_cone_hat_and_skin_name(self) -> None:
        client = FakeClient()
        client.cape_selected = ""
        client.cone_selected = ""
        client.skin_selected = ""

        self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("", client.cape_selected)
        self.assertEqual("", client.cone_selected)
        self.assertEqual("", client.skin_selected)

    def test_puts_the_restored_cape_cone_hat_and_skin_names_into_the_config_file(self) -> None:
        # The picker clicks save each name they pick, so the restore has to save the one it puts back.
        for saved in ("not-available.png", ""):
            with self.subTest(saved=saved):
                client = FakeClient()
                client.cape_selected = saved
                client.cone_selected = saved
                client.skin_selected = saved

                self.verifier.verify_legacy_clickgui(client)

                self.assertEqual(
                    {"cape_selected": saved, "cone_selected": saved, "skin_selected": saved},
                    client.config_on_disk,
                )

    def test_x_ray_page_scrolls_past_sixty_four_wheel_events_to_a_block_on_a_long_list(self) -> None:
        client = FakeClient()
        client.xray_long_list = True
        client.xray_page_scroll_max = 240
        client.xray_page_barrier_scroll = 220
        client.xray_opaque_blocks = [f"minecraft:acacia_{number}" for number in range(220)]
        listed = list(client.xray_opaque_blocks)

        proof = self.verifier.verify_legacy_clickgui(client)

        self.assertFalse(proof["xrayEditBlocksExtraInput"]["afterRemoveContains"])
        self.assertEqual(sorted(listed), sorted(client.xray_opaque_blocks))

    def test_x_ray_page_scroll_stops_at_both_ends_when_the_wheel_no_longer_moves_the_list(self) -> None:
        client = FakeClient()
        client.xray_long_list = True
        client.xray_page_scroll_max = 150
        client.xray_page_barrier_scroll = 10_000
        wheel_events = 0
        post = client.post

        def counting_post(path: str, payload: dict[str, Any]) -> dict[str, Any]:
            nonlocal wheel_events
            wheel_events += payload.get("event") == "scroll"
            return post(path, payload)

        client.post = counting_post  # type: ignore[method-assign]
        state = client.get("/state")
        client.page = "XRAY"
        state = client.get("/state")

        with self.assertRaises(SystemExit) as raised:
            self.verifier.reveal_xray_page_entry(client, state, "minecraft:barrier", add=False)

        self.assertIn("Could not find X-Ray page entry", str(raised.exception))
        # A turn at each of the list's 151 scroll positions on the way down (the last no longer moves it), then as many up.
        self.assertEqual(302, wheel_events)

    def test_x_ray_checks_reach_a_block_past_the_rows_the_popup_and_page_show(self) -> None:
        listed = [f"minecraft:acacia_{name}" for name in range(17)]
        client = FakeClient()
        client.xray_long_list = True
        client.xray_opaque_blocks = list(listed)

        self.verifier.verify_legacy_clickgui(client)

        self.assertEqual(sorted(listed), sorted(client.xray_opaque_blocks))

    def test_a_failed_check_gives_back_a_listed_barrier_past_the_rows_the_popup_shows(self) -> None:
        listed = [f"minecraft:acacia_{name}" for name in range(17)] + ["minecraft:barrier"]
        client = FakeClient(ignore_hiders_page=True)
        client.xray_long_list = True
        client.xray_opaque_blocks = list(listed)

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Hiders", str(raised.exception))
        self.assertEqual(sorted(listed), sorted(client.xray_opaque_blocks))

    def test_collapses_the_panels_it_expanded_after_putting_the_settings_back(self) -> None:
        # The Nick Hider mapping stays when the check's own remove click is ignored, so putting the settings
        # back has to reach the Nick Hider row again, in the Hiders panel the check had expanded.
        client = FakeClient(collapsed_panels=("Hiders",))
        client.ignore_nick_remove = 1

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Nick Hider Edit Names remove expected", str(raised.exception))
        self.assertEqual({}, client.nick_name_mappings)
        self.assertEqual({"Hiders"}, client.collapsed_panels)

    def test_writes_the_image_fixtures_where_the_client_lists_them_and_takes_only_those_out(self) -> None:
        class WatchingClient(FakeClient):
            """Notes every file in the config folder whenever the verifier asks for the state."""

            def __init__(self, config_dir: Path) -> None:
                super().__init__(ignore_slider=ignore_slider)
                self.config_dir = config_dir
                self.seen: set[str] = set()

            def get(self, path: str) -> dict[str, Any]:
                self.seen |= {file.relative_to(self.config_dir).as_posix() for file in self.config_dir.rglob("*") if file.is_file()}
                return super().get(path)

        for ignore_slider in (False, True):
            with self.subTest(ignore_slider=ignore_slider), tempfile.TemporaryDirectory() as folder:
                config_dir = Path(folder)
                (config_dir / "images").mkdir()
                (config_dir / "images" / "mine.png").write_bytes(b"mine")
                (config_dir / "images" / "zz_floyd_verify_a.png").write_bytes(b"also mine")
                client = WatchingClient(config_dir)

                try:
                    self.verifier.verify_legacy_clickgui(client, config_dir / "config.json")
                except SystemExit:
                    self.assertTrue(ignore_slider)

                self.assertEqual(
                    {
                        "images/zz_floyd_verify_a.png", "images/zz_floyd_verify_b.png",
                        "images/zz_floyd_cone_verify_a.png", "images/zz_floyd_cone_verify_b.png",
                        "images/mine.png", "skins/zz_floyd_skin_verify_a.png", "skins/zz_floyd_skin_verify_b.png",
                    },
                    client.seen,
                )
                self.assertEqual(
                    {"images/mine.png", "images/zz_floyd_verify_a.png"},
                    {file.relative_to(config_dir).as_posix() for file in config_dir.rglob("*") if file.is_file()},
                )
                self.assertEqual(b"also mine", (config_dir / "images" / "zz_floyd_verify_a.png").read_bytes())

    def test_puts_back_a_saved_skin_cape_and_cone_image_the_pickers_no_longer_list(self) -> None:
        client = FakeClient()
        client.skin_selected = "not-available.png"
        client.cape_selected = "gone-cape.png"
        client.cone_selected = "gone-cone.png"

        self.verifier.verify_legacy_clickgui(client)

        self.assertEqual("not-available.png", client.skin_selected)
        self.assertEqual("gone-cape.png", client.cape_selected)
        self.assertEqual("gone-cone.png", client.cone_selected)

    def test_rejects_a_cape_previous_button_that_does_nothing_from_a_saved_name_the_picker_lacks(self) -> None:
        client = FakeClient()
        client.cape_selected = "gone-cape.png"
        client.ignore_cape_previous = True

        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_legacy_clickgui(client)

        self.assertIn("Cape page Previous click expected the cape before", str(raised.exception))
        self.assertEqual("gone-cape.png", client.cape_selected)

    def test_checks_cape_previous_against_the_cape_next_selected_and_restores_the_saved_name(self) -> None:
        client = FakeClient()
        client.cape_selected = "gone-cape.png"
        self.verifier.open_cape_page(client, "floyd-verify-cape-page")

        proof = self.verifier.verify_cape_page_controls(client)

        self.assertEqual("gone-cape.png", proof["before"]["selected"])
        self.assertEqual("zz_floyd_verify_a.png", proof["afterNext"]["selected"])
        self.assertEqual("zz_floyd_verify_b.png", proof["afterPrevious"]["selected"])
        self.assertEqual("gone-cape.png", proof["restored"]["selected"])
        self.assertEqual("gone-cape.png", client.cape_selected)

    def test_a_failed_fixture_write_leaves_no_partial_file_behind(self) -> None:
        real_open = Path.open

        class FailingHandle:
            def __init__(self, handle: Any) -> None:
                self.handle = handle

            def __enter__(self) -> "FailingHandle":
                return self

            def __exit__(self, *exc: Any) -> None:
                self.handle.close()

            def write(self, data: bytes) -> int:
                self.handle.write(data[:3])
                self.handle.flush()
                raise OSError("disk full")

        def flaky_open(path: Path, mode: str = "r", *args: Any, **kwargs: Any) -> Any:
            handle = real_open(path, mode, *args, **kwargs)
            return FailingHandle(handle) if path.name == "zz_floyd_verify_b.png" else handle

        with tempfile.TemporaryDirectory() as folder:
            config_dir = Path(folder)
            client = FakeClient()

            with unittest.mock.patch.object(Path, "open", flaky_open), self.assertRaises(OSError):
                self.verifier.verify_legacy_clickgui(client, config_dir / "config.json")

            self.assertEqual([], [file for file in config_dir.rglob("*") if file.is_file()])

    def test_leaves_a_fixture_the_user_already_has_alone_and_notes_only_the_ones_it_made(self) -> None:
        with tempfile.TemporaryDirectory() as folder:
            config_dir = Path(folder)
            (config_dir / "images").mkdir()
            (config_dir / "images" / "zz_floyd_verify_a.png").write_bytes(b"mine")
            created: list[Path] = []

            self.verifier.prepare_cape_verifier_assets(config_dir / "config.json", created)

            self.assertNotIn(config_dir / "images" / "zz_floyd_verify_a.png", created)
            self.assertEqual(b"mine", (config_dir / "images" / "zz_floyd_verify_a.png").read_bytes())
            self.assertEqual(5, len(created))
            self.assertTrue(all(path.read_bytes().startswith(b"\x89PNG") for path in created))

    def test_clicks_an_expanded_panel_row_where_no_later_panel_covers_it(self) -> None:
        # At 427x240 Theme's header is drawn over the lower part of the expanded Render panel: the middle
        # of its X-Ray row, (82.5, 64), is Theme's header.
        client = StockCompactBrowserClient()
        state = client.get("/state")
        self.assertEqual(("Theme", "header", None), client.hit(82.5, 64.0))

        result = self.verifier.click_browser_entry(client, state, "X-Ray", button=0)

        self.assertTrue(result["handled"])
        self.assertEqual(1, len(client.clicks))
        click = client.clicks[0]
        self.assertEqual(("Render", "row", "X-Ray"), client.hit(click["x"], click["y"]))
        self.assertEqual(0, click["button"])

    def test_scrolls_a_panel_over_a_point_no_later_panel_covers(self) -> None:
        client = StockCompactBrowserClient()
        state = client.get("/state")
        render_header = state["legacyGui"]["moduleBrowser"]["headers"][0]

        wheel = self.verifier.browser_wheel_payload(state, "Render", render_header["bounds"], 1)

        self.assertEqual("scroll", wheel["event"])
        self.assertEqual(("Render", "header", None), client.hit(wheel["x"], wheel["y"]))

    def test_refuses_to_click_a_row_that_later_panels_fully_cover(self) -> None:
        client = StockCompactBrowserClient()
        state = client.get("/state")
        # A Theme panel as wide as the screen, drawn over every Render row.
        state["legacyGui"]["moduleBrowser"]["headers"][2]["bounds"] = {"left": 0, "top": 54, "right": 427, "bottom": 100}

        with self.assertRaises(SystemExit) as raised:
            self.verifier.click_browser_entry(client, state, "X-Ray", button=0)

        self.assertIn("covered by the panels drawn above it", str(raised.exception))
        self.assertEqual([], client.clicks)


class FakeClient:
    latest: "FakeClient"
    # Settings whose value the client keeps in its config file: the picker clicks save it, the bridge's setSetting
    # only when the request says "persist".
    SAVED_SELECTIONS = ("cape_selected", "cone_selected", "skin_selected")

    def __setattr__(self, name: str, value: Any) -> None:
        object.__setattr__(self, name, value)
        if name in self.SAVED_SELECTIONS and not self.__dict__.get("bridge_write", False):
            self.config_on_disk[name] = value

    def __init__(
        self,
        toggle_mob_on_right_click: bool = False,
        omit_xray_extra: bool = False,
        ignore_popup_toggle: bool = False,
        ignore_slider: bool = False,
        ignore_color_chroma: bool = False,
        ignore_string_edit: bool = False,
        ignore_selector: bool = False,
        ignore_stalk_target_input: bool = False,
        ignore_xray_block_add: bool = False,
        ignore_xray_page: bool = False,
        ignore_mob_filter_add: bool = False,
        ignore_name_mapping_save: bool = False,
        ignore_hud_layout: bool = False,
        ignore_cape_cycle: bool = False,
        ignore_cone_cycle: bool = False,
        ignore_skin_cycle: bool = False,
        ignore_skin_toggle: bool = False,
        ignore_player_size_slider: bool = False,
        ignore_camera_slider: bool = False,
        ignore_gui_style_fade: bool = False,
        ignore_render_page_time: bool = False,
        ignore_camera_page: bool = False,
        ignore_hiders_page: bool = False,
        ignore_animations_page: bool = False,
        ignore_mob_esp_page: bool = False,
        ignore_cosmetic_page: bool = False,
        ignore_skin_page: bool = False,
        ignore_cape_page: bool = False,
        ignore_cone_page: bool = False,
        ignore_player_size_page: bool = False,
        collapsed_panels: tuple[str, ...] = (),
    ) -> None:
        FakeClient.latest = self
        self.config_on_disk: dict[str, str] = {}
        self.bridge_write = False
        # Entries the user already had: the verifier's own rows never list or remove these, and a removal that
        # is logged here would have lost their color or place.
        self.user_entries: set[str] = set()
        self.removed_entries: list[str] = []
        self.ignore_nick_remove = 0
        self.ignore_mob_remove = 0
        self.ignore_f5_distance = False
        # A long X-Ray block list: the barrier's row is listed only while the Add Block field is filtered to
        # it (popup) or once the page has been scrolled to it (page).
        self.xray_long_list = False
        self.xray_page_scroll = 0
        # How far the X-Ray page's wheel can scroll, and the scroll position that brings the barrier's row into view.
        self.xray_page_scroll_max = 3
        self.xray_page_barrier_scroll = 2
        # Long mob filter and name mapping lists: the verifier's own row is out of view, and the popup lists it
        # only while the Add Name (or Original) field is focused and holds a part of the name.
        self.mob_long_list = False
        self.mapping_long_list = False
        # How far the Mob ESP Filters and Name Mappings pages' lists are scrolled, and the filter whose color picker
        # the Mob ESP Filters page has open under its row.
        self.mob_page_scroll = 0
        self.mapping_page_scroll = 0
        self.mob_page_expanded: str | None = None
        # The cape page's Previous button reports a click that it handled without changing the selection.
        self.ignore_cape_previous = False
        self.screen = "gg.floyd.clickgui.LegacyFloydClickGUI"
        self.screen_title: str | None = None
        self.page = "HUB"
        self.xray_enabled = False
        self.xray_opacity = 0.5
        self.xray_opaque_blocks = ["minecraft:glass"]
        self.expanded_xray_blocks = False
        self.mob_enabled = False
        self.mob_tracers = False
        self.mob_highlight = "Outline"
        self.mob_star_mobs = False
        self.mob_default_chroma = False
        self.mob_name_filters: list[str] = []
        self.expanded_mob_filters = False
        self.expanded_color = False
        self.instance_title = ""
        self.editing_string = False
        self.server_id_hider = False
        self.profile_id_hider = False
        self.player_esp_enabled = False
        self.screen_requests: list[str] = []
        self.borderless_windowed = False
        self.camera_speed = 1.0
        self.freelook_distance = 4.0
        self.f5_disable_front = False
        self.f5_disable_back = False
        self.f5_no_clip = False
        self.f5_scroll_enabled = False
        self.f5_reset_on_toggle = False
        self.f5_distance = 4.0
        self.no_hurt_camera = False
        self.remove_fire_overlay = False
        self.hide_entity_fire = False
        self.disable_attached_arrows = False
        self.remove_explosion_particles = False
        self.disable_hunger_bar = False
        self.hide_potion_effects = False
        self.third_person_crosshair = False
        self.remove_falling_blocks = False
        self.remove_tab_ping = False
        self.no_armor_target = "Off"
        self.player_size_enabled = False
        self.player_size_target = "Self"
        self.player_scale_x = 1.0
        self.player_scale_y = 1.0
        self.player_scale_z = 1.0
        self.stalk_target = ""
        self.stalk_chroma = False
        self.expanded_stalk_target = False
        self.expanded_stalk_color = False
        self.nick_name_mappings: dict[str, str] = {}
        self.cape_selected = "zz_floyd_verify_a.png"
        self.cape_available = ["zz_floyd_verify_a.png", "zz_floyd_verify_b.png"]
        self.cone_selected = "zz_floyd_cone_verify_a.png"
        self.cone_available = ["zz_floyd_cone_verify_a.png", "zz_floyd_cone_verify_b.png"]
        self.cone_height = 0.9
        self.cone_radius = 0.45
        self.cone_y_offset = -0.7
        self.cone_rotation = 0.0
        self.cone_spin_speed = 0.0
        self.skin_selected = "zz_floyd_skin_verify_a.png"
        self.skin_available = ["zz_floyd_skin_verify_a.png", "zz_floyd_skin_verify_b.png"]
        self.skin_self = False
        self.skin_others = False
        self.gui_text_chroma = True
        self.gui_text_fade = False
        self.render_custom_time = False
        self.render_time_value = 50.0
        self.animations_enabled = False
        self.anim_pos_x = 0.0
        self.anim_rotate_only_swing = False
        self.anim_cancel_re_equip = False
        self.anim_hide_hand = False
        self.anim_classic_click = False
        self.cosmetic_custom_skin = False
        self.cosmetic_cape = False
        self.cosmetic_cone = False
        self.color_picker_open = False
        self.color_picker_title = "Button Text"
        self.color_picker_target = "gui_text"
        self.skin_dropdown_open = False
        self.cone_dropdown_open = False
        self.cone_editing_index = -1
        self.expanded_name_mappings = False
        self.mapping_focused_field: str | None = None
        self.mapping_original_buffer = ""
        self.mapping_fake_buffer = ""
        self.text_editor_title: str | None = None
        self.pending_mapping_real: str | None = None
        self.active_action_input: str | None = None
        self.action_input_buffer = ""
        self.popup: dict[str, Any] | None = None
        self.collapsed_panels = set(collapsed_panels)
        self.panel_toggles: list[str] = []
        self.toggle_mob_on_right_click = toggle_mob_on_right_click
        self.omit_xray_extra = omit_xray_extra
        self.ignore_popup_toggle = ignore_popup_toggle
        self.ignore_slider = ignore_slider
        self.ignore_color_chroma = ignore_color_chroma
        self.ignore_string_edit = ignore_string_edit
        self.ignore_selector = ignore_selector
        self.ignore_stalk_target_input = ignore_stalk_target_input
        self.ignore_xray_block_add = ignore_xray_block_add
        self.ignore_xray_page = ignore_xray_page
        self.ignore_mob_filter_add = ignore_mob_filter_add
        self.ignore_name_mapping_save = ignore_name_mapping_save
        self.ignore_hud_layout = ignore_hud_layout
        self.ignore_cape_cycle = ignore_cape_cycle
        self.ignore_cone_cycle = ignore_cone_cycle
        self.ignore_skin_cycle = ignore_skin_cycle
        self.ignore_skin_toggle = ignore_skin_toggle
        self.ignore_player_size_slider = ignore_player_size_slider
        self.ignore_camera_slider = ignore_camera_slider
        self.ignore_gui_style_fade = ignore_gui_style_fade
        self.ignore_render_page_time = ignore_render_page_time
        self.ignore_camera_page = ignore_camera_page
        self.ignore_hiders_page = ignore_hiders_page
        self.ignore_animations_page = ignore_animations_page
        self.ignore_mob_esp_page = ignore_mob_esp_page
        self.ignore_cosmetic_page = ignore_cosmetic_page
        self.ignore_skin_page = ignore_skin_page
        self.ignore_cape_page = ignore_cape_page
        self.ignore_cone_page = ignore_cone_page
        self.ignore_player_size_page = ignore_player_size_page

    def temp_entry(self, names: Any, prefix: str) -> str | None:
        """The entry the verifier added under `prefix`, never one of the user's."""
        return next((name for name in names if name.startswith(prefix) and name not in self.user_entries), None)

    def remove_temp_entry(self, names: Any, prefix: str) -> None:
        """A click on the remove button of the verifier's own row."""
        name = self.temp_entry(names, prefix)
        if name is None:
            return
        if isinstance(names, dict):
            self.remove_mapping(name)
        else:
            self.remove_mob_filter(name)

    def remove_mob_filter(self, name: str) -> None:
        """FloydMobEsp.removeNameFilter: takes out every filter equal to `name` ignoring case."""
        removed = [entry for entry in self.mob_name_filters if java_equals_ignore_case(entry, name)]
        self.mob_name_filters[:] = [entry for entry in self.mob_name_filters if entry not in removed]
        self.removed_entries.extend(removed)

    def remove_mapping(self, real_name: str) -> None:
        """FloydNickHider.removeNameMapping: takes out the first mapping whose name equals `real_name` ignoring case."""
        key = next((key for key in self.nick_name_mappings if java_equals_ignore_case(key, real_name)), None)
        if key is not None:
            self.nick_name_mappings.pop(key)
            self.removed_entries.append(key)

    # The popups show this many rows of the entries that contain what was typed in their input.
    POPUP_VISIBLE_ROWS = 12

    def mob_row_listed(self, name: str) -> bool:
        query = self.action_input_buffer.strip()
        if not self.mob_long_list:
            return True
        matching = sorted((n for n in self.mob_name_filters if java_contains_ignore_case(n, query)), key=str.lower)
        return self.active_action_input == "MOB_ADD_NAME" and query != "" and name in matching[: self.POPUP_VISIBLE_ROWS]

    def mapping_row_listed(self, name: str) -> bool:
        query = self.mapping_original_buffer.strip()
        if not self.mapping_long_list:
            return True
        matching = sorted((n for n in self.nick_name_mappings if java_contains_ignore_case(n, query)), key=str.lower)
        return self.mapping_focused_field == "ORIGINAL" and query != "" and name in matching[: self.POPUP_VISIBLE_ROWS]

    def xray_row_listed(self, block_id: str) -> bool:
        query = self.action_input_buffer.strip().lower()
        return not self.xray_long_list or (self.active_action_input == "XRAY_ADD_BLOCK" and query != "" and query in block_id)

    def get(self, path: str) -> dict[str, Any]:
        if path != "/state":
            raise AssertionError(path)
        return self.state()

    def post(self, path: str, payload: dict[str, Any]) -> dict[str, Any]:
        if path == "/action":
            return self.action(payload)
        if path == "/screenshot":
            return {"ok": True, "path": payload.get("fileName", "fake.png"), "screen": self.screen}
        if path == "/type":
            handled = self.editing_string or self.active_action_input is not None or self.mapping_focused_field is not None or self.cone_editing_index >= 0 or self.text_editor_title is not None
            if self.editing_string and not self.ignore_string_edit:
                self.instance_title = payload["text"]
            elif self.text_editor_title == "Map Real Name":
                if payload.get("submit", False):
                    self.pending_mapping_real = payload["text"].strip()
                    self.text_editor_title = f"Fake Name for {self.pending_mapping_real}"
            elif self.text_editor_title is not None and self.text_editor_title.startswith("Fake Name for "):
                if payload.get("submit", False):
                    real = self.pending_mapping_real or self.text_editor_title.removeprefix("Fake Name for ")
                    fake = payload["text"].strip()
                    if real and fake and not self.ignore_name_mapping_save:
                        self.nick_name_mappings[real] = fake
                    self.pending_mapping_real = None
                    self.text_editor_title = None
            elif self.text_editor_title == "Add Mob Name Filter":
                if payload.get("submit", False):
                    name = payload["text"].strip()
                    if name and not self.ignore_mob_filter_add and name not in self.mob_name_filters:
                        self.mob_name_filters.append(name)
                        self.mob_name_filters.sort(key=str.lower)
                    self.text_editor_title = None
            elif self.cone_editing_index >= 0:
                if not self.ignore_cone_page:
                    self.set_cone_value(self.cone_editing_index, float(payload["text"]))
                self.cone_editing_index = -1
            elif self.active_action_input == "STALK_TARGET":
                self.action_input_buffer = payload["text"]
                if payload.get("submit", False) and not self.ignore_stalk_target_input:
                    self.stalk_target = self.action_input_buffer.strip()
                    self.action_input_buffer = ""
            elif self.active_action_input == "XRAY_ADD_BLOCK":
                self.action_input_buffer = payload["text"]
                if payload.get("submit", False) and not self.ignore_xray_block_add:
                    block_id = self.action_input_buffer.strip().lower()
                    if block_id and block_id not in self.xray_opaque_blocks:
                        self.xray_opaque_blocks.append(block_id)
                        self.xray_opaque_blocks.sort()
                    self.action_input_buffer = ""
            elif self.active_action_input == "MOB_ADD_NAME":
                self.action_input_buffer = payload["text"]
                if payload.get("submit", False) and not self.ignore_mob_filter_add:
                    name = self.action_input_buffer.strip()
                    if name and name not in self.mob_name_filters:
                        self.mob_name_filters.append(name)
                        self.mob_name_filters.sort(key=str.lower)
                    self.action_input_buffer = ""
            elif self.mapping_focused_field == "ORIGINAL":
                self.mapping_original_buffer = payload["text"]
            elif self.mapping_focused_field == "FAKE":
                self.mapping_fake_buffer = payload["text"]
            self.editing_string = False
            if self.popup is not None and self.popup.get("displayName") == "Stalk Player":
                self.popup = self.stalk_popup()
            elif self.popup is not None and self.popup.get("displayName") == "X-Ray":
                self.popup = self.xray_popup()
            elif self.popup is not None and self.popup.get("displayName") == "Mob ESP":
                self.popup = self.mob_popup()
            elif self.popup is not None and self.popup.get("displayName") == "Nick Hider":
                self.popup = self.nick_hider_popup()
            elif self.page == "CONE_HAT":
                self.popup = None
            else:
                self.popup = self.instance_popup()
            return {"ok": True, "handled": handled}
        if path == "/screen":
            name = payload.get("screen")
            self.screen_requests.append(name)
            if name == "close":
                self.screen = ""
                self.screen_title = None
                self.popup = None
            elif name in ("floyd", "floydaddons", "legacy", "legacygui", "oldgui"):
                # Same as /fa: the primary settings screen, not the legacy GUI.
                self.screen = "gg.floyd.clickgui.FloydSettingsScreen"
                self.screen_title = None
                self.popup = None
            elif name in ("legacyhub", "legacybrowser"):
                self.screen = "gg.floyd.clickgui.LegacyFloydClickGUI"
                self.screen_title = None
                self.page = "HUB" if name == "legacyhub" else "MODULE_BROWSER"
                self.popup = None
                self.expanded_xray_blocks = False
                self.expanded_mob_filters = False
                self.expanded_color = False
                self.expanded_stalk_target = False
                self.expanded_name_mappings = False
                self.mapping_focused_field = None
                self.mapping_original_buffer = ""
                self.mapping_fake_buffer = ""
                self.active_action_input = None
                self.action_input_buffer = ""
                self.text_editor_title = None
                self.pending_mapping_real = None
                self.mob_page_scroll = 0
                self.mapping_page_scroll = 0
                self.mob_page_expanded = None
            else:
                return {"ok": False, "error": "unknown_screen"}
            return {"ok": True}
        if path != "/mouse":
            raise AssertionError(path)

        x = payload["x"]
        y = payload["y"]
        button = payload["button"]
        handled = False
        if self.screen != "gg.floyd.clickgui.LegacyFloydClickGUI":
            return {"ok": True, "handled": False}
        if payload.get("event") == "scroll":
            amount = int(payload["verticalAmount"])
            if self.page == "XRAY":
                self.xray_page_scroll = max(0, min(self.xray_page_scroll_max, self.xray_page_scroll - amount))
            elif self.page == "MOB_ESP_FILTERS":
                step = self.PAGE_WHEEL_ROWS * self.MOB_PAGE_ROW
                self.mob_page_scroll = max(0, min(self.mob_page_max_scroll(), self.mob_page_scroll - amount * step))
            elif self.page == "NAME_MAPPINGS":
                step = self.PAGE_WHEEL_ROWS * self.MAPPING_PAGE_ROW
                self.mapping_page_scroll = max(0, min(self.mapping_page_max_scroll(), self.mapping_page_scroll - amount * step))
            else:
                return {"ok": True, "handled": False}
            return {"ok": True, "handled": True}
        header = self.browser_header_at(x, y) if self.page == "MODULE_BROWSER" and button == 1 else None
        if header is not None:
            self.collapsed_panels ^= {header}
            self.panel_toggles.append(header)
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_button()):
            self.screen = "gg.floyd.clickgui.ClickGUI"
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_edit_ui_button()):
            self.page = "GUI_STYLE"
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_render_label()):
            self.page = "RENDER"
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_camera_label()):
            self.page = "CAMERA"
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_cosmetic_label()):
            self.page = "COSMETIC"
            handled = True
        elif self.page == "HUB" and inside(x, y, self.hub_nick_hider_label()):
            self.page = "NICK_HIDER"
            handled = True
        elif self.page == "NICK_HIDER" and inside(x, y, self.nick_hider_player_size_bounds()):
            self.page = "PLAYER_SIZE"
            handled = True
        elif self.page == "NICK_HIDER" and inside(x, y, self.nick_hider_edit_names_bounds()):
            self.page = "NAME_MAPPINGS"
            handled = True
        elif self.page == "NAME_MAPPINGS" and (hit := self.page_hit(self.name_mapping_page_entries(), self.MAPPING_PAGE_VIEWPORT, x, y)):
            if hit["kind"] == "ADD_MANUAL":
                self.text_editor_title = "Map Real Name"
            elif hit["kind"] == "REMOVE":
                self.remove_mapping(hit["realName"])
            handled = True
        elif self.page == "PLAYER_SIZE" and inside(x, y, self.player_size_page_toggle_bounds()):
            if not self.ignore_player_size_page:
                self.player_size_enabled = not self.player_size_enabled
            handled = True
        elif self.page == "PLAYER_SIZE" and inside(x, y, self.player_size_page_target_bounds()):
            if not self.ignore_player_size_page:
                options = self.player_size_options()
                self.player_size_target = options[(options.index(self.player_size_target) + 1) % len(options)]
            handled = True
        elif self.page == "PLAYER_SIZE" and inside(x, y, self.player_size_page_x_bounds()):
            if not self.ignore_player_size_page:
                self.player_scale_x += -0.1 if button == 1 else 0.1
            handled = True
        elif self.page == "PLAYER_SIZE" and inside(x, y, self.player_size_page_y_bounds()):
            if not self.ignore_player_size_page:
                self.player_scale_y += -0.1 if button == 1 else 0.1
            handled = True
        elif self.page == "PLAYER_SIZE" and inside(x, y, self.player_size_page_z_bounds()):
            if not self.ignore_player_size_page:
                self.player_scale_z += -0.1 if button == 1 else 0.1
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_disable_front_bounds()):
            if not self.ignore_camera_page:
                self.f5_disable_front = not self.f5_disable_front
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_disable_back_bounds()):
            if not self.ignore_camera_page:
                self.f5_disable_back = not self.f5_disable_back
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_no_clip_bounds()):
            if not self.ignore_camera_page:
                self.f5_no_clip = not self.f5_no_clip
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_scroll_bounds()):
            if not self.ignore_camera_page:
                self.f5_scroll_enabled = not self.f5_scroll_enabled
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_reset_bounds()):
            if not self.ignore_camera_page:
                self.f5_reset_on_toggle = not self.f5_reset_on_toggle
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_speed_bounds()):
            if not self.ignore_camera_page:
                bounds = self.camera_speed_bounds()
                self.camera_speed = 0.1 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 9.9
            handled = True
        elif self.page == "CAMERA" and inside(x, y, self.camera_f5_distance_bounds()):
            if not self.ignore_camera_page:
                bounds = self.camera_f5_distance_bounds()
                self.f5_distance = 1.0 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 19.0
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_no_hurt_camera_bounds()):
            if not self.ignore_hiders_page:
                self.no_hurt_camera = not self.no_hurt_camera
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_remove_fire_overlay_bounds()):
            if not self.ignore_hiders_page:
                self.remove_fire_overlay = not self.remove_fire_overlay
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_hide_entity_fire_bounds()):
            if not self.ignore_hiders_page:
                self.hide_entity_fire = not self.hide_entity_fire
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_disable_arrows_bounds()):
            if not self.ignore_hiders_page:
                self.disable_attached_arrows = not self.disable_attached_arrows
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_no_explosion_particles_bounds()):
            if not self.ignore_hiders_page:
                self.remove_explosion_particles = not self.remove_explosion_particles
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_disable_hunger_bar_bounds()):
            if not self.ignore_hiders_page:
                self.disable_hunger_bar = not self.disable_hunger_bar
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_hide_potion_effects_bounds()):
            if not self.ignore_hiders_page:
                self.hide_potion_effects = not self.hide_potion_effects
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_server_id_bounds()):
            if not self.ignore_hiders_page:
                self.server_id_hider = not self.server_id_hider
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_profile_id_bounds()):
            if not self.ignore_hiders_page:
                self.profile_id_hider = not self.profile_id_hider
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_remove_falling_blocks_bounds()):
            if not self.ignore_hiders_page:
                self.remove_falling_blocks = not self.remove_falling_blocks
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_remove_tab_ping_bounds()):
            if not self.ignore_hiders_page:
                self.remove_tab_ping = not self.remove_tab_ping
            handled = True
        elif self.page == "HIDERS" and inside(x, y, self.hiders_no_armor_bounds()):
            if not self.ignore_hiders_page:
                options = self.no_armor_options()
                self.no_armor_target = options[(options.index(self.no_armor_target) + 1) % len(options)]
            handled = True
        elif self.page == "XRAY" and inside(x, y, self.xray_page_barrier_remove_bounds()):
            if not self.ignore_xray_page and "minecraft:barrier" in self.xray_opaque_blocks:
                self.xray_opaque_blocks.remove("minecraft:barrier")
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_enabled_bounds()):
            if not self.ignore_animations_page:
                self.animations_enabled = not self.animations_enabled
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_pos_x_bounds()):
            if not self.ignore_animations_page:
                bounds = self.animations_pos_x_bounds()
                self.anim_pos_x = -150.0 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 300.0
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_rotate_only_swing_bounds()):
            if not self.ignore_animations_page:
                self.anim_rotate_only_swing = not self.anim_rotate_only_swing
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_cancel_re_equip_bounds()):
            if not self.ignore_animations_page:
                self.anim_cancel_re_equip = not self.anim_cancel_re_equip
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_hide_hand_bounds()):
            if not self.ignore_animations_page:
                self.anim_hide_hand = not self.anim_hide_hand
            handled = True
        elif self.page == "ANIMATIONS" and inside(x, y, self.animations_classic_click_bounds()):
            if not self.ignore_animations_page:
                self.anim_classic_click = not self.anim_classic_click
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_tracers_page_bounds()):
            if not self.ignore_mob_esp_page:
                self.mob_tracers = not self.mob_tracers
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_highlight_page_bounds()):
            if not self.ignore_mob_esp_page:
                highlights = ["Outline", "Box", "None"]
                self.mob_highlight = highlights[(highlights.index(self.mob_highlight) + 1) % len(highlights)]
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_star_page_bounds()):
            if not self.ignore_mob_esp_page:
                self.mob_star_mobs = not self.mob_star_mobs
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_default_color_page_bounds()):
            self.color_picker_open = True
            self.color_picker_title = "Default ESP"
            self.color_picker_target = "mob_default"
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_tracer_color_page_bounds()):
            self.color_picker_open = True
            self.color_picker_title = "Stalk Tracer"
            self.color_picker_target = "mob_stalk"
            handled = True
        elif self.page == "MOB_ESP" and inside(x, y, self.mob_esp_edit_filters_page_bounds()):
            self.page = "MOB_ESP_FILTERS"
            handled = True
        elif self.page == "MOB_ESP_FILTERS" and (hit := self.page_hit(self.mob_filter_page_entries(), self.MOB_PAGE_VIEWPORT, x, y)):
            if hit["kind"] == "ADD_MANUAL_NAME":
                self.text_editor_title = "Add Mob Name Filter"
            elif hit["kind"] == "COLOR":
                self.mob_page_expanded = None if self.mob_page_expanded == hit["key"] else hit["key"]
            elif hit["kind"] == "REMOVE_NAME":
                self.remove_mob_filter(hit["key"])
                if self.mob_page_expanded is not None and java_equals_ignore_case(self.mob_page_expanded, hit["key"]):
                    self.mob_page_expanded = None
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_custom_skin_bounds()):
            if not self.ignore_cosmetic_page:
                self.cosmetic_custom_skin = not self.cosmetic_custom_skin
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_cape_bounds()):
            if not self.ignore_cosmetic_page:
                self.cosmetic_cape = not self.cosmetic_cape
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_skin_config_bounds()):
            self.page = "SKIN"
            self.skin_dropdown_open = False
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_cape_config_bounds()):
            self.page = "CAPE"
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_cone_config_bounds()):
            self.page = "CONE_HAT"
            self.cone_dropdown_open = False
            self.cone_editing_index = -1
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_cone_bounds()):
            if not self.ignore_cosmetic_page:
                self.cosmetic_cone = not self.cosmetic_cone
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_target_bounds()):
            if not self.ignore_cosmetic_page:
                options = self.player_size_options()
                self.player_size_target = options[(options.index(self.player_size_target) + 1) % len(options)]
            handled = True
        elif self.page == "CAPE" and inside(x, y, self.cape_page_next_bounds()):
            if not self.ignore_cape_page:
                index = self.cape_available.index(self.cape_selected) if self.cape_selected in self.cape_available else -1
                self.cape_selected = self.cape_available[(index + 1) % len(self.cape_available)]
            handled = True
        elif self.page == "CAPE" and inside(x, y, self.cape_page_previous_bounds()):
            if not self.ignore_cape_page and not self.ignore_cape_previous:
                index = self.cape_available.index(self.cape_selected) if self.cape_selected in self.cape_available else 0
                self.cape_selected = self.cape_available[(index - 1) % len(self.cape_available)]
            handled = True
        elif self.page == "CAPE" and inside(x, y, self.cape_page_open_folder_bounds()):
            handled = True
        elif self.page == "CONE_HAT" and self.cone_dropdown_open and inside(x, y, self.cone_dropdown_bounds()):
            row_height = (self.cone_dropdown_bounds()["bottom"] - self.cone_dropdown_bounds()["top"]) / max(1, len(self.cone_available))
            index = int((y - self.cone_dropdown_bounds()["top"]) / row_height)
            if not self.ignore_cone_page and 0 <= index < len(self.cone_available):
                self.cone_selected = self.cone_available[index]
            self.cone_dropdown_open = False
            handled = True
        elif self.page == "CONE_HAT" and inside(x, y, self.cone_page_slider_bounds(0)):
            if not self.ignore_cone_page:
                self.cone_height = self.cone_slider_value(0, x)
            handled = True
        elif self.page == "CONE_HAT" and any(inside(x, y, self.cone_page_input_bounds(index)) for index in range(5)):
            for index in range(5):
                if inside(x, y, self.cone_page_input_bounds(index)):
                    self.cone_editing_index = index
                    handled = True
                    break
        elif self.page == "CONE_HAT" and inside(x, y, self.cone_page_dropdown_button_bounds()):
            self.cone_dropdown_open = not self.cone_dropdown_open
            handled = True
        elif self.page == "CONE_HAT" and inside(x, y, self.cone_page_open_folder_bounds()):
            handled = True
        elif self.page == "SKIN" and self.skin_dropdown_open and inside(x, y, self.skin_dropdown_bounds()):
            row_height = (self.skin_dropdown_bounds()["bottom"] - self.skin_dropdown_bounds()["top"]) / max(1, len(self.skin_available))
            index = int((y - self.skin_dropdown_bounds()["top"]) / row_height)
            if not self.ignore_skin_page and 0 <= index < len(self.skin_available):
                self.skin_selected = self.skin_available[index]
            self.skin_dropdown_open = False
            handled = True
        elif self.page == "SKIN" and inside(x, y, self.skin_page_custom_bounds()):
            if not self.ignore_skin_page:
                self.cosmetic_custom_skin = not self.cosmetic_custom_skin
            handled = True
        elif self.page == "SKIN" and inside(x, y, self.skin_page_self_bounds()):
            if not self.ignore_skin_page:
                self.skin_self = not self.skin_self
            handled = True
        elif self.page == "SKIN" and inside(x, y, self.skin_page_others_bounds()):
            if not self.ignore_skin_page:
                self.skin_others = not self.skin_others
            handled = True
        elif self.page == "SKIN" and inside(x, y, self.skin_page_open_folder_bounds()):
            handled = True
        elif self.page == "SKIN" and inside(x, y, self.skin_page_dropdown_button_bounds()):
            self.skin_dropdown_open = not self.skin_dropdown_open
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_x_bounds()):
            if not self.ignore_cosmetic_page:
                bounds = self.cosmetic_x_bounds()
                self.player_scale_x = -1.0 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 6.0
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_y_bounds()):
            if not self.ignore_cosmetic_page:
                bounds = self.cosmetic_y_bounds()
                self.player_scale_y = -1.0 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 6.0
            handled = True
        elif self.page == "COSMETIC" and inside(x, y, self.cosmetic_z_bounds()):
            if not self.ignore_cosmetic_page:
                bounds = self.cosmetic_z_bounds()
                self.player_scale_z = -1.0 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 6.0
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_time_changer_bounds()):
            if not self.ignore_render_page_time:
                self.render_custom_time = not self.render_custom_time
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_time_bounds()):
            if not self.ignore_render_page_time:
                bounds = self.render_time_bounds()
                self.render_time_value = ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 100.0
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_player_esp_bounds()):
            if not self.ignore_render_page_time:
                self.player_esp_enabled = not self.player_esp_enabled
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_crosshair_bounds()):
            self.third_person_crosshair = not self.third_person_crosshair
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_xray_toggle_bounds()):
            self.xray_enabled = not self.xray_enabled
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_opacity_bounds()):
            bounds = self.render_opacity_bounds()
            self.xray_opacity = 0.05 + ((x - bounds["left"]) / (bounds["right"] - bounds["left"])) * 0.95
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_reload_blocks_bounds()):
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_mob_toggle_bounds()):
            self.mob_enabled = not self.mob_enabled
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_edit_blocks_bounds()):
            self.page = "XRAY"
            self.xray_page_scroll = 0
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_hiders_bounds()):
            self.page = "HIDERS"
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_animations_bounds()):
            self.page = "ANIMATIONS"
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_mob_config_bounds()):
            self.page = "MOB_ESP"
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_stalk_bounds()):
            self.stalk_target = ""
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_borderless_bounds()):
            self.borderless_windowed = not self.borderless_windowed
            handled = True
        elif self.page == "RENDER" and inside(x, y, self.render_title_bounds()):
            self.editing_string = True
            handled = True
        elif self.page == "GUI_STYLE" and inside(x, y, self.gui_style_text_pick_bounds()):
            self.color_picker_open = True
            self.color_picker_title = "Button Text"
            self.color_picker_target = "gui_text"
            handled = True
        elif self.color_picker_open and inside(x, y, self.color_picker_fade_bounds()):
            if self.color_picker_target == "gui_text" and not self.ignore_gui_style_fade:
                self.gui_text_fade = not self.gui_text_fade
                if self.gui_text_fade:
                    self.gui_text_chroma = False
            handled = True
        elif self.color_picker_open and inside(x, y, self.color_picker_chroma_bounds()):
            if self.color_picker_target == "gui_text":
                self.gui_text_chroma = not self.gui_text_chroma
                if self.gui_text_chroma:
                    self.gui_text_fade = False
            elif self.color_picker_target == "mob_default":
                self.mob_default_chroma = not self.mob_default_chroma
            elif self.color_picker_target == "mob_stalk":
                self.stalk_chroma = not self.stalk_chroma
            handled = True
        elif self.color_picker_open and inside(x, y, self.color_picker_apply_bounds()):
            self.color_picker_open = False
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.xray_bounds()):
            if button == 0:
                self.xray_enabled = not self.xray_enabled
            self.expanded_xray_blocks = False
            self.active_action_input = None
            self.action_input_buffer = ""
            self.popup = self.xray_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.mob_bounds()):
            if button == 0 or self.toggle_mob_on_right_click:
                self.mob_enabled = not self.mob_enabled
            self.expanded_mob_filters = False
            self.expanded_color = False
            self.active_action_input = None
            self.action_input_buffer = ""
            self.popup = self.mob_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.stalk_bounds()):
            if button == 0:
                self.stalk_target = ""
            self.expanded_stalk_target = False
            self.expanded_stalk_color = False
            self.active_action_input = None
            self.action_input_buffer = ""
            self.popup = self.stalk_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.inventory_hud_bounds()):
            self.popup = self.inventory_hud_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.custom_scoreboard_bounds()):
            self.popup = self.custom_scoreboard_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.nick_hider_bounds()):
            self.expanded_name_mappings = False
            self.mapping_focused_field = None
            self.mapping_original_buffer = ""
            self.mapping_fake_buffer = ""
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.cape_bounds()):
            self.popup = self.cape_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.cone_hat_bounds()):
            self.popup = self.cone_hat_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.custom_skin_bounds()):
            self.popup = self.custom_skin_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.player_size_bounds()):
            self.popup = self.player_size_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "X-Ray" and inside(x, y, self.opacity_bounds()):
            if not self.ignore_slider:
                self.xray_opacity = 0.05 + ((x - (self.opacity_bounds()["left"] + 8)) / (self.opacity_bounds()["right"] - self.opacity_bounds()["left"] - 16)) * 0.95
            self.popup = self.xray_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "X-Ray" and inside(x, y, self.xray_extra_bounds()):
            self.expanded_xray_blocks = not self.expanded_xray_blocks
            self.popup = self.xray_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "X-Ray" and self.expanded_xray_blocks and inside(x, y, self.xray_input_bounds()):
            self.active_action_input = "XRAY_ADD_BLOCK"
            self.action_input_buffer = ""
            self.popup = self.xray_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "X-Ray" and self.expanded_xray_blocks and inside(x, y, self.xray_submit_bounds()):
            if self.action_input_buffer and not self.ignore_xray_block_add:
                block_id = self.action_input_buffer.strip().lower()
                if block_id not in self.xray_opaque_blocks:
                    self.xray_opaque_blocks.append(block_id)
                    self.xray_opaque_blocks.sort()
            self.action_input_buffer = ""
            self.active_action_input = "XRAY_ADD_BLOCK"
            self.popup = self.xray_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "X-Ray" and self.expanded_xray_blocks and inside(x, y, self.xray_barrier_remove_bounds()):
            if "minecraft:barrier" in self.xray_opaque_blocks:
                self.xray_opaque_blocks.remove("minecraft:barrier")
            self.popup = self.xray_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and self.expanded_color and inside(x, y, self.default_color_chroma_bounds()):
            if not self.ignore_color_chroma:
                self.mob_default_chroma = not self.mob_default_chroma
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and inside(x, y, self.tracers_bounds()):
            if not self.ignore_popup_toggle:
                self.mob_tracers = not self.mob_tracers
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and inside(x, y, self.default_color_bounds()):
            self.expanded_color = True
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and inside(x, y, self.mob_filters_extra_bounds()):
            self.expanded_mob_filters = not self.expanded_mob_filters
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and self.expanded_mob_filters and inside(x, y, self.mob_name_input_bounds()):
            self.active_action_input = "MOB_ADD_NAME"
            self.action_input_buffer = ""
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and self.expanded_mob_filters and inside(x, y, self.mob_name_submit_bounds()):
            if self.action_input_buffer and not self.ignore_mob_filter_add:
                name = self.action_input_buffer.strip()
                if name not in self.mob_name_filters:
                    self.mob_name_filters.append(name)
                    self.mob_name_filters.sort(key=str.lower)
            self.action_input_buffer = ""
            self.active_action_input = "MOB_ADD_NAME"
            self.popup = self.mob_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Mob ESP" and self.expanded_mob_filters and inside(x, y, self.mob_verifier_remove_bounds()) and (
            self.temp_entry(self.mob_name_filters, "FloydVerifierMob") is None
            or self.mob_row_listed(self.temp_entry(self.mob_name_filters, "FloydVerifierMob"))
        ):
            if self.ignore_mob_remove > 0:
                self.ignore_mob_remove -= 1
            else:
                self.remove_temp_entry(self.mob_name_filters, "FloydVerifierMob")
            self.popup = self.mob_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.instance_bounds()):
            if button == 0:
                self.instance_title = ""
            self.popup = self.instance_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.freecam_bounds()):
            self.popup = self.freecam_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.freelook_bounds()):
            self.popup = self.freelook_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.f5_bounds()):
            self.popup = self.f5_popup()
            handled = True
        elif self.page == "MODULE_BROWSER" and inside(x, y, self.no_armor_bounds()):
            if button == 0 and not self.ignore_selector:
                self.no_armor_target = "Self" if self.no_armor_target == "Off" else "Off"
            self.popup = self.no_armor_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Instance Name" and inside(x, y, self.instance_title_bounds()):
            self.editing_string = True
            self.popup = self.instance_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Freecam" and inside(x, y, self.freecam_speed_bounds()):
            if not self.ignore_camera_slider:
                bounds = self.freecam_speed_bounds()
                self.camera_speed = 0.1 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 9.9
            self.popup = self.freecam_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Freelook" and inside(x, y, self.freelook_distance_bounds()):
            if not self.ignore_camera_slider:
                bounds = self.freelook_distance_bounds()
                self.freelook_distance = 1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 19.0
            self.popup = self.freelook_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_disable_front_bounds()):
            self.f5_disable_front = not self.f5_disable_front
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_disable_back_bounds()):
            self.f5_disable_back = not self.f5_disable_back
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_no_clip_bounds()):
            self.f5_no_clip = not self.f5_no_clip
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_scroll_bounds()):
            self.f5_scroll_enabled = not self.f5_scroll_enabled
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_reset_bounds()):
            self.f5_reset_on_toggle = not self.f5_reset_on_toggle
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "F5 Customizer" and inside(x, y, self.f5_distance_bounds()):
            if not self.ignore_camera_slider and not self.ignore_f5_distance:
                bounds = self.f5_distance_bounds()
                self.f5_distance = 1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 19.0
            self.popup = self.f5_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "No Armor" and inside(x, y, self.no_armor_target_bounds()):
            if not self.ignore_selector:
                options = self.no_armor_options()
                self.no_armor_target = options[(options.index(self.no_armor_target) + 1) % len(options)]
            self.popup = self.no_armor_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Player Size" and inside(x, y, self.player_size_target_bounds()):
            if not self.ignore_selector:
                options = self.player_size_options()
                self.player_size_target = options[(options.index(self.player_size_target) + 1) % len(options)]
            self.popup = self.player_size_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Player Size" and inside(x, y, self.player_size_x_bounds()):
            if not self.ignore_player_size_slider:
                bounds = self.player_size_x_bounds()
                self.player_scale_x = -1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 6.0
            self.popup = self.player_size_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Player Size" and inside(x, y, self.player_size_y_bounds()):
            if not self.ignore_player_size_slider:
                bounds = self.player_size_y_bounds()
                self.player_scale_y = -1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 6.0
            self.popup = self.player_size_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Player Size" and inside(x, y, self.player_size_z_bounds()):
            if not self.ignore_player_size_slider:
                bounds = self.player_size_z_bounds()
                self.player_scale_z = -1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 6.0
            self.popup = self.player_size_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Stalk Player" and inside(x, y, self.stalk_extra_bounds()):
            self.expanded_stalk_target = not self.expanded_stalk_target
            self.popup = self.stalk_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Stalk Player" and self.expanded_stalk_color and inside(x, y, self.stalk_color_chroma_bounds()):
            if not self.ignore_color_chroma:
                self.stalk_chroma = not self.stalk_chroma
            self.popup = self.stalk_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Stalk Player" and self.expanded_stalk_target and inside(x, y, self.stalk_input_bounds()):
            self.active_action_input = "STALK_TARGET"
            self.action_input_buffer = ""
            self.popup = self.stalk_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Stalk Player" and self.expanded_stalk_target and inside(x, y, self.stalk_submit_bounds()):
            if self.action_input_buffer and not self.ignore_stalk_target_input:
                self.stalk_target = self.action_input_buffer.strip()
                self.action_input_buffer = ""
            self.active_action_input = "STALK_TARGET"
            self.popup = self.stalk_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Stalk Player" and inside(x, y, self.stalk_color_bounds()):
            self.expanded_stalk_color = True
            self.popup = self.stalk_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Nick Hider" and inside(x, y, self.name_mappings_extra_bounds()):
            self.expanded_name_mappings = not self.expanded_name_mappings
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Nick Hider" and self.expanded_name_mappings and inside(x, y, self.name_mapping_original_bounds()):
            self.mapping_focused_field = "ORIGINAL"
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Nick Hider" and self.expanded_name_mappings and inside(x, y, self.name_mapping_fake_bounds()):
            self.mapping_focused_field = "FAKE"
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Nick Hider" and self.expanded_name_mappings and inside(x, y, self.name_mapping_save_bounds()):
            real = self.mapping_original_buffer.strip()
            fake = self.mapping_fake_buffer.strip()
            if real and fake and not self.ignore_name_mapping_save:
                self.nick_name_mappings[real] = fake
            self.mapping_original_buffer = ""
            self.mapping_fake_buffer = ""
            self.mapping_focused_field = "ORIGINAL"
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Nick Hider" and self.expanded_name_mappings and inside(x, y, self.name_mapping_remove_bounds()) and (
            self.temp_entry(self.nick_name_mappings, "FloydVerifierReal") is None
            or self.mapping_row_listed(self.temp_entry(self.nick_name_mappings, "FloydVerifierReal"))
        ):
            if self.ignore_nick_remove > 0:
                self.ignore_nick_remove -= 1
            else:
                self.remove_temp_entry(self.nick_name_mappings, "FloydVerifierReal")
            self.popup = self.nick_hider_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Cape" and inside(x, y, self.cape_image_bounds()):
            if not self.ignore_cape_cycle:
                index = self.cape_available.index(self.cape_selected) if self.cape_selected in self.cape_available else -1
                self.cape_selected = self.cape_available[(index + 1) % len(self.cape_available)]
            self.popup = self.cape_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Cape" and inside(x, y, self.cape_open_folder_bounds()):
            self.popup = self.cape_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Cone Hat" and any(inside(x, y, self.cone_number_bounds(index)) for index in range(5)):
            for index in range(5):
                if inside(x, y, self.cone_number_bounds(index)):
                    self.set_cone_value(index, self.cone_popup_slider_value(index, x))
                    break
            self.popup = self.cone_hat_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Cone Hat" and inside(x, y, self.cone_image_bounds()):
            if not self.ignore_cone_cycle:
                index = self.cone_available.index(self.cone_selected) if self.cone_selected in self.cone_available else -1
                self.cone_selected = self.cone_available[(index + 1) % len(self.cone_available)]
            self.popup = self.cone_hat_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Cone Hat" and inside(x, y, self.cone_open_folder_bounds()):
            self.popup = self.cone_hat_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Custom Skin" and inside(x, y, self.skin_self_bounds()):
            if not self.ignore_skin_toggle:
                self.skin_self = not self.skin_self
            self.popup = self.custom_skin_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Custom Skin" and inside(x, y, self.skin_others_bounds()):
            if not self.ignore_skin_toggle:
                self.skin_others = not self.skin_others
            self.popup = self.custom_skin_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Custom Skin" and inside(x, y, self.skin_image_bounds()):
            if not self.ignore_skin_cycle:
                index = self.skin_available.index(self.skin_selected) if self.skin_selected in self.skin_available else -1
                self.skin_selected = self.skin_available[(index + 1) % len(self.skin_available)]
            self.popup = self.custom_skin_popup()
            handled = True
        elif self.popup is not None and self.popup.get("displayName") == "Custom Skin" and inside(x, y, self.skin_open_folder_bounds()):
            self.popup = self.custom_skin_popup()
            handled = True
        elif (
            self.popup is not None
            and self.popup.get("displayName") in {"Inventory HUD", "Custom Scoreboard"}
            and inside(x, y, self.inventory_hud_layout_bounds())
        ):
            if not self.ignore_hud_layout:
                self.screen = "gg.floyd.clickgui.HudManager"
                self.screen_title = "HUD Manager"
                self.popup = None
            handled = True
        return {"ok": True, "handled": handled}

    def action(self, payload: dict[str, Any]) -> dict[str, Any]:
        """The bridge's setModuleEnabled/setSetting actions for the modules the verifier restores."""
        if payload.get("action") == "setModuleEnabled":
            field = {"x-ray": "xray_enabled", "mob esp": "mob_enabled"}[payload["module"]]
            setattr(self, field, bool(payload["enabled"]))
        elif payload.get("action") == "setSetting":
            field = {
                ("x-ray", "Opacity"): "xray_opacity",
                ("mob esp", "Tracers"): "mob_tracers",
                ("freelook", "Distance"): "freelook_distance",
                ("custom cape", "Image"): "cape_selected",
                ("cone hat", "Image"): "cone_selected",
                ("custom skin", "Skin"): "skin_selected",
            }[(payload["module"], payload["setting"])]
            self.bridge_write = True
            setattr(self, field, payload["value"])
            self.bridge_write = False
            if payload.get("persist") and field in self.SAVED_SELECTIONS:
                self.config_on_disk[field] = payload["value"]
        return {"ok": True}

    def state(self) -> dict[str, Any]:
        return {
            "screen": self.screen,
            "screenTitle": self.screen_title,
            "render": {
                "xray": {"enabled": self.xray_enabled, "opacity": self.xray_opacity, "opaqueBlocks": list(self.xray_opaque_blocks)},
                "playerEsp": {"enabled": self.player_esp_enabled},
                "mobEsp": {
                    "enabled": self.mob_enabled,
                    "tracers": self.mob_tracers,
                    "highlight": self.mob_highlight,
                    "hitboxes": self.mob_highlight == "Box",
                    "starMobs": self.mob_star_mobs,
                    "nameFilters": list(self.mob_name_filters),
                    "typeFilters": [],
                    "stalkEnabled": bool(self.stalk_target),
                    "stalkTarget": self.stalk_target,
                    "settings": {"stalkChroma": self.stalk_chroma, "defaultChroma": self.mob_default_chroma},
                },
                "core": {
                    "windowTitle": self.instance_title,
                    "customTime": self.render_custom_time,
                    "customTimeValue": self.render_time_value,
                    "borderlessWindowed": self.borderless_windowed,
                },
                "hiders": {
                    "settings": {
                        "noHurtCamera": self.no_hurt_camera,
                        "removeFireOverlay": self.remove_fire_overlay,
                        "hideEntityFire": self.hide_entity_fire,
                        "disableAttachedArrows": self.disable_attached_arrows,
                        "removeExplosionParticles": self.remove_explosion_particles,
                        "disableHungerBar": self.disable_hunger_bar,
                        "hidePotionEffects": self.hide_potion_effects,
                        "thirdPersonCrosshair": self.third_person_crosshair,
                        "removeFallingBlocks": self.remove_falling_blocks,
                        "removeTabPing": self.remove_tab_ping,
                        "serverIdHider": self.server_id_hider,
                        "profileIdHider": self.profile_id_hider,
                        "noArmorMode": self.no_armor_target,
                    }
                },
                "animations": {
                    "enabled": self.animations_enabled,
                    "position": {"x": self.anim_pos_x / 100.0, "y": 0.0, "z": 0.0},
                    "rotation": {"x": 0.0, "y": 0.0, "z": 0.0},
                    "scale": 1.0,
                    "swingDuration": 6,
                    "rotateOnlySwing": self.anim_rotate_only_swing,
                    "cancelReEquip": self.anim_cancel_re_equip,
                    "hideEmptyMainHand": self.anim_hide_hand,
                    "classicClick": self.anim_classic_click,
                    "settings": {
                        "posX": self.anim_pos_x,
                        "rotateOnlySwing": self.anim_rotate_only_swing,
                        "cancelReEquip": self.anim_cancel_re_equip,
                        "hideHand": self.anim_hide_hand,
                        "classicClick": self.anim_classic_click,
                    },
                },
            },
            "camera": {
                "features": {
                    "freecamSpeed": self.camera_speed,
                    "freelookDistance": self.freelook_distance,
                    "f5": {
                        "disableFront": self.f5_disable_front,
                        "disableBack": self.f5_disable_back,
                        "noClip": self.f5_no_clip,
                        "scrollEnabled": self.f5_scroll_enabled,
                        "resetOnToggle": self.f5_reset_on_toggle,
                        "distance": self.f5_distance,
                    },
                }
            },
            "playerFeatures": {
                "nickHider": {
                    "settings": {
                        "nameMappings": dict(sorted(self.nick_name_mappings.items(), key=lambda item: item[0].lower())),
                    }
                },
                "playerSize": {
                    "enabled": self.player_size_enabled,
                    "settings": {
                        "scaleX": self.player_scale_x,
                        "scaleY": self.player_scale_y,
                        "scaleZ": self.player_scale_z,
                        "sizeTarget": self.player_size_target,
                    }
                }
            },
            "cosmetics": {
                "cape": {
                    "capeEnabled": self.cosmetic_cape,
                    "selectedCape": self.cape_selected,
                    "availableCapes": list(self.cape_available),
                },
                "coneHat": {
                    "coneHatEnabled": self.cosmetic_cone,
                    "selectedImage": self.cone_selected,
                    "availableImages": list(self.cone_available),
                    "height": self.cone_height,
                    "radius": self.cone_radius,
                    "yOffset": self.cone_y_offset,
                    "rotation": self.cone_rotation,
                    "rotationSpeed": self.cone_spin_speed,
                },
                "skin": {
                    "settings": {
                        "customSkin": self.cosmetic_custom_skin,
                        "self": self.skin_self,
                        "others": self.skin_others,
                        "selectedSkin": self.skin_selected,
                        "availableSkins": list(self.skin_available),
                    }
                }
            },
            "clickGui": {
                "legacyButtonTextChroma": self.gui_text_chroma,
                "legacyButtonTextFade": self.gui_text_fade,
            },
            "legacyGui": {
                "page": self.page,
                "panel": {"left": 0, "top": 0, "right": 1920, "bottom": 1080} if self.page == "MODULE_BROWSER" else None,
                "screen": {"left": 0, "top": 0, "right": 1920, "bottom": 1080},
                "labels": {
                    "Render": self.hub_render_label(),
                    "Camera": self.hub_camera_label(),
                    "Cosmetic": self.hub_cosmetic_label(),
                    "Nick Hider": self.hub_nick_hider_label(),
                },
                "rows": self.page_rows(),
                "textEditor": self.text_editor_title,
                "renderEditor": {"entries": self.render_page_entries() if self.page == "RENDER" else [], "activeSlider": None, "titleFocused": self.editing_string},
                "xrayEditor": {
                    "entries": self.xray_page_entries() if self.page == "XRAY" else [],
                    "scroll": self.xray_page_scroll,
                    "viewport": dict(self.XRAY_PAGE_VIEWPORT) if self.page == "XRAY" else None,
                },
                "mobFilterEditor": {
                    "entries": self.mob_filter_page_entries() if self.page == "MOB_ESP_FILTERS" else [],
                    "scroll": self.mob_page_scroll,
                    "viewport": dict(self.MOB_PAGE_VIEWPORT) if self.page == "MOB_ESP_FILTERS" else None,
                    "expandedColor": {"key": self.mob_page_expanded, "isName": True} if self.page == "MOB_ESP_FILTERS" and self.mob_page_expanded else None,
                },
                "nameMappingEditor": {
                    "entries": self.name_mapping_page_entries() if self.page == "NAME_MAPPINGS" else [],
                    "scroll": self.mapping_page_scroll,
                    "viewport": dict(self.MAPPING_PAGE_VIEWPORT) if self.page == "NAME_MAPPINGS" else None,
                },
                "animationsEditor": {"entries": self.animations_page_entries() if self.page == "ANIMATIONS" else []},
                "mobEspEditor": {"entries": self.mob_esp_page_entries() if self.page == "MOB_ESP" else []},
                "cameraEditor": {"entries": self.camera_page_entries() if self.page == "CAMERA" else []},
                "hidersEditor": {"entries": self.hiders_page_entries() if self.page == "HIDERS" else []},
                "cosmeticEditor": {"entries": self.cosmetic_page_entries() if self.page == "COSMETIC" else []},
                "nickHiderEditor": {"entries": self.nick_hider_page_entries() if self.page == "NICK_HIDER" else []},
                "skinSettingsEditor": {"entries": self.skin_page_entries() if self.page == "SKIN" else []},
                "skinDropdownOpen": self.skin_dropdown_open,
                "skinDropdownButton": self.skin_page_dropdown_button_bounds() if self.page == "SKIN" else {"left": 0, "top": 0, "right": 0, "bottom": 0},
                "skinDropdownBounds": self.skin_dropdown_bounds() if self.page == "SKIN" and self.skin_dropdown_open else {"left": 0, "top": 0, "right": 0, "bottom": 0},
                "skinDropdownItems": list(self.skin_available),
                "capeButtons": {
                    "previous": self.cape_page_previous_bounds() if self.page == "CAPE" else {"left": 0, "top": 0, "right": 0, "bottom": 0},
                    "next": self.cape_page_next_bounds() if self.page == "CAPE" else {"left": 0, "top": 0, "right": 0, "bottom": 0},
                    "openFolder": self.cape_page_open_folder_bounds() if self.page == "CAPE" else {"left": 0, "top": 0, "right": 0, "bottom": 0},
                },
                "coneControls": self.cone_controls_state() if self.page == "CONE_HAT" else {
                    "sliders": [],
                    "inputs": [],
                    "dropdownButton": {"left": 0, "top": 0, "right": 0, "bottom": 0},
                    "dropdownBounds": {"left": 0, "top": 0, "right": 0, "bottom": 0},
                    "dropdownOpen": False,
                    "dropdownItems": list(self.cone_available),
                    "openFolder": {"left": 0, "top": 0, "right": 0, "bottom": 0},
                    "editingIndex": -1,
                    "editBuffer": "",
                },
                "hubButtons": {"clickGui": self.hub_button(), "editUi": self.hub_edit_ui_button()},
                "colorPicker": self.color_picker_title if self.color_picker_open else None,
                "colorPickerBounds": self.color_picker_bounds() if self.color_picker_open else None,
                "guiStyleEditor": {
                    "entries": [
                        {"target": "TEXT", "bounds": self.gui_style_text_pick_bounds()},
                        {"target": "BUTTON_BORDER", "bounds": {"left": 194, "top": 246, "right": 230, "bottom": 264}},
                        {"target": "GUI_BORDER", "bounds": {"left": 194, "top": 270, "right": 230, "bottom": 288}},
                    ]
                },
                "moduleBrowser": {
                    "headers": [
                        {"category": category, "bounds": self.browser_header_bounds(index), "collapsed": category in self.collapsed_panels, "scroll": 0}
                        for index, category in enumerate(BROWSER_PANELS)
                    ],
                    "entries": [
                        {"category": category, **entry}
                        for category, rows in BROWSER_PANELS.items()
                        if category not in self.collapsed_panels
                        for entry in self.browser_entries()
                        if entry["displayName"] in rows
                    ],
                },
                "modulePopup": self.popup,
            },
        }

    def browser_entries(self) -> list[dict[str, Any]]:
        return [
            {"displayName": "X-Ray", "bounds": self.xray_bounds()},
            {"displayName": "Mob ESP", "bounds": self.mob_bounds()},
            {"displayName": "Stalk Player", "bounds": self.stalk_bounds()},
            {"displayName": "Inventory HUD", "bounds": self.inventory_hud_bounds()},
            {"displayName": "Custom Scoreboard", "bounds": self.custom_scoreboard_bounds()},
            {"displayName": "Instance Name", "bounds": self.instance_bounds()},
            {"displayName": "Freecam", "bounds": self.freecam_bounds()},
            {"displayName": "Freelook", "bounds": self.freelook_bounds()},
            {"displayName": "F5 Customizer", "bounds": self.f5_bounds()},
            {"displayName": "Nick Hider", "bounds": self.nick_hider_bounds()},
            {"displayName": "No Armor", "bounds": self.no_armor_bounds()},
            {"displayName": "Cape", "bounds": self.cape_bounds()},
            {"displayName": "Cone Hat", "bounds": self.cone_hat_bounds()},
            {"displayName": "Custom Skin", "bounds": self.custom_skin_bounds()},
            {"displayName": "Player Size", "bounds": self.player_size_bounds()},
        ]

    @staticmethod
    def browser_header_bounds(index: int) -> dict[str, int]:
        # Off to the right of every clickable fake control, above every browser row.
        return {"left": 1700 + 110 * index, "top": 20, "right": 1800 + 110 * index, "bottom": 44}

    def browser_header_at(self, x: float, y: float) -> str | None:
        return next((category for index, category in enumerate(BROWSER_PANELS) if inside(x, y, self.browser_header_bounds(index))), None)

    @staticmethod
    def unclicked_bounds(index: int) -> dict[str, int]:
        # Popup rows the verifier only reads, stacked where no fake control can catch a stray click.
        return {"left": 1400, "top": 100 + 20 * index, "right": 1650, "bottom": 118 + 20 * index}

    @staticmethod
    def hub_button() -> dict[str, int]:
        return {"left": 246, "top": 191, "right": 320, "bottom": 209}

    @staticmethod
    def hub_edit_ui_button() -> dict[str, int]:
        return {"left": 650, "top": 169, "right": 714, "bottom": 187}

    @staticmethod
    def hub_render_label() -> dict[str, int]:
        return {"left": 915, "top": 566, "right": 1006, "bottom": 589}

    @staticmethod
    def hub_camera_label() -> dict[str, int]:
        return {"left": 928, "top": 630, "right": 994, "bottom": 653}

    @staticmethod
    def hub_cosmetic_label() -> dict[str, int]:
        return {"left": 907, "top": 532, "right": 1013, "bottom": 555}

    @staticmethod
    def hub_nick_hider_label() -> dict[str, int]:
        return {"left": 893, "top": 600, "right": 1027, "bottom": 623}

    @staticmethod
    def render_player_esp_bounds() -> dict[str, int]:
        return {"left": 360, "top": 56, "right": 526, "bottom": 74}

    @staticmethod
    def render_player_esp_config_bounds() -> dict[str, int]:
        return {"left": 530, "top": 56, "right": 596, "bottom": 74}

    @staticmethod
    def render_crosshair_bounds() -> dict[str, int]:
        return {"left": 360, "top": 79, "right": 600, "bottom": 97}

    @staticmethod
    def render_xray_toggle_bounds() -> dict[str, int]:
        return {"left": 360, "top": 125, "right": 600, "bottom": 143}

    @staticmethod
    def render_opacity_bounds() -> dict[str, int]:
        return {"left": 360, "top": 148, "right": 600, "bottom": 166}

    @staticmethod
    def render_time_changer_bounds() -> dict[str, int]:
        return {"left": 360, "top": 286, "right": 476, "bottom": 304}

    def page_rows(self) -> list[dict[str, Any]]:
        if self.page == "RENDER":
            return self.render_page_rows()
        if self.page == "PLAYER_SIZE":
            return self.player_size_page_rows()
        return []

    @staticmethod
    def render_time_bounds() -> dict[str, int]:
        return {"left": 480, "top": 286, "right": 596, "bottom": 304}

    @staticmethod
    def render_edit_blocks_bounds() -> dict[str, int]:
        return {"left": 360, "top": 171, "right": 476, "bottom": 189}

    @staticmethod
    def render_reload_blocks_bounds() -> dict[str, int]:
        return {"left": 480, "top": 171, "right": 596, "bottom": 189}

    @staticmethod
    def render_mob_toggle_bounds() -> dict[str, int]:
        return {"left": 360, "top": 217, "right": 526, "bottom": 235}

    @staticmethod
    def render_hiders_bounds() -> dict[str, int]:
        return {"left": 360, "top": 263, "right": 476, "bottom": 281}

    @staticmethod
    def render_mob_config_bounds() -> dict[str, int]:
        return {"left": 530, "top": 217, "right": 596, "bottom": 235}

    @staticmethod
    def render_animations_bounds() -> dict[str, int]:
        return {"left": 480, "top": 263, "right": 596, "bottom": 281}

    @staticmethod
    def render_stalk_bounds() -> dict[str, int]:
        return {"left": 360, "top": 309, "right": 600, "bottom": 327}

    @staticmethod
    def render_borderless_bounds() -> dict[str, int]:
        return {"left": 360, "top": 332, "right": 600, "bottom": 350}

    @staticmethod
    def render_title_bounds() -> dict[str, int]:
        return {"left": 360, "top": 355, "right": 600, "bottom": 373}

    def render_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "MODULE_TOGGLE", "settingName": "Player ESP", "bounds": self.render_player_esp_bounds()},
            {"kind": "NAV_PLAYER_ESP", "settingName": "Config", "bounds": self.render_player_esp_config_bounds()},
            {"kind": "MODULE_TOGGLE", "settingName": "3rd Person Crosshair", "bounds": self.render_crosshair_bounds()},
            {"kind": "XRAY_TOGGLE", "settingName": "X-Ray", "bounds": self.render_xray_toggle_bounds()},
            {"kind": "SLIDER", "settingName": "Opacity", "bounds": self.render_opacity_bounds()},
            {"kind": "NAV_XRAY", "settingName": "Edit Blocks", "bounds": self.render_edit_blocks_bounds()},
            {"kind": "RELOAD_XRAY", "settingName": "Reload Blocks", "bounds": self.render_reload_blocks_bounds()},
            {"kind": "MODULE_TOGGLE", "settingName": "Mob ESP", "bounds": self.render_mob_toggle_bounds()},
            {"kind": "NAV_MOB_ESP", "settingName": "Config", "bounds": self.render_mob_config_bounds()},
            {"kind": "NAV_HIDERS", "settingName": "Hiders", "bounds": self.render_hiders_bounds()},
            {"kind": "NAV_ANIMATIONS", "settingName": "Attack Animation", "bounds": self.render_animations_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Time Changer", "bounds": self.render_time_changer_bounds()},
            {"kind": "SLIDER", "settingName": "Time", "bounds": self.render_time_bounds()},
            {"kind": "STALK", "settingName": "Stalk", "bounds": self.render_stalk_bounds()},
            {"kind": "BORDERLESS", "settingName": "Borderless Window", "bounds": self.render_borderless_bounds()},
            {"kind": "TITLE_FIELD", "settingName": "Instance Title", "bounds": self.render_title_bounds()},
        ]

    def render_page_rows(self) -> list[dict[str, Any]]:
        return [
            {"label": "X-Ray", "kind": "HEADER", "bounds": {"left": 360, "top": 102, "right": 600, "bottom": 120}},
            {"label": f"X-Ray: {'ON' if self.xray_enabled else 'OFF'}", "kind": "BUTTON", "bounds": self.render_xray_toggle_bounds()},
            {"label": f"X-Ray Opacity: {round(self.xray_opacity * 100)}%", "kind": "BUTTON", "bounds": self.render_opacity_bounds()},
            {"label": "Edit Blocks", "kind": "BUTTON", "bounds": self.render_edit_blocks_bounds()},
            {"label": "Reload Blocks", "kind": "BUTTON", "bounds": self.render_reload_blocks_bounds()},
            {"label": "ESP", "kind": "HEADER", "bounds": {"left": 360, "top": 194, "right": 600, "bottom": 212}},
            {"label": f"Mob ESP: {'ON' if self.mob_enabled else 'OFF'}", "kind": "BUTTON", "bounds": self.render_mob_toggle_bounds()},
            {"label": "Config", "kind": "BUTTON", "bounds": self.render_mob_config_bounds()},
            {"label": f"Player ESP: {'ON' if self.player_esp_enabled else 'OFF'}", "kind": "BUTTON", "bounds": self.render_player_esp_bounds()},
            {"label": "Config", "kind": "BUTTON", "bounds": self.render_player_esp_config_bounds()},
            {"label": "Other", "kind": "HEADER", "bounds": {"left": 360, "top": 240, "right": 600, "bottom": 258}},
            {"label": "Hiders", "kind": "BUTTON", "bounds": self.render_hiders_bounds()},
            {"label": "Attack Animation", "kind": "BUTTON", "bounds": self.render_animations_bounds()},
            {"label": f"Time Changer: {'ON' if self.render_custom_time else 'OFF'}", "kind": "BUTTON", "bounds": self.render_time_changer_bounds()},
            {"label": f"Time: {round(self.render_time_value)}%", "kind": "BUTTON", "bounds": self.render_time_bounds()},
            {"label": f"3rd Person Crosshair: {'ON' if self.third_person_crosshair else 'OFF'}", "kind": "BUTTON", "bounds": self.render_crosshair_bounds()},
            {"label": "Stalk", "kind": "BUTTON", "bounds": self.render_stalk_bounds()},
            {"label": f"Borderless Window: {'ON' if self.borderless_windowed else 'OFF'}", "kind": "BUTTON", "bounds": self.render_borderless_bounds()},
            {"label": f"Instance Title: {self.instance_title}", "kind": "BUTTON", "bounds": self.render_title_bounds()},
        ]

    # The X-Ray page's list area, which holds every row the fake X-Ray page gives.
    XRAY_PAGE_VIEWPORT = {"left": 560, "top": 60, "right": 700, "bottom": 340}

    @staticmethod
    def xray_page_barrier_remove_bounds() -> dict[str, int]:
        return {"left": 676, "top": 90, "right": 694, "bottom": 106}

    def xray_page_entries(self) -> list[dict[str, Any]]:
        entries: list[dict[str, Any]] = []
        if self.xray_long_list:
            entries.append({"block": "minecraft:acacia_0", "add": False, "bounds": {"left": 676, "top": 300, "right": 694, "bottom": 316}})
        if "minecraft:barrier" in self.xray_opaque_blocks and (not self.xray_long_list or self.xray_page_scroll >= self.xray_page_barrier_scroll):
            entries.append({"block": "minecraft:barrier", "add": False, "bounds": self.xray_page_barrier_remove_bounds()})
        return entries

    @staticmethod
    def animations_enabled_bounds() -> dict[str, int]:
        return {"left": 850, "top": 512, "right": 1070, "bottom": 532}

    @staticmethod
    def animations_pos_x_bounds() -> dict[str, int]:
        return {"left": 850, "top": 536, "right": 1070, "bottom": 556}

    @staticmethod
    def animations_cancel_re_equip_bounds() -> dict[str, int]:
        return {"left": 850, "top": 752, "right": 1070, "bottom": 772}

    @staticmethod
    def animations_rotate_only_swing_bounds() -> dict[str, int]:
        return {"left": 850, "top": 728, "right": 1070, "bottom": 748}

    @staticmethod
    def animations_hide_hand_bounds() -> dict[str, int]:
        return {"left": 850, "top": 776, "right": 1070, "bottom": 796}

    @staticmethod
    def animations_classic_click_bounds() -> dict[str, int]:
        return {"left": 850, "top": 800, "right": 1070, "bottom": 820}

    def animations_page_entries(self) -> list[dict[str, Any]]:
        sliders = [
            ("Pos X", self.animations_pos_x_bounds()),
            ("Pos Y", {"left": 850, "top": 560, "right": 1070, "bottom": 580}),
            ("Pos Z", {"left": 850, "top": 584, "right": 1070, "bottom": 604}),
            ("Rot X", {"left": 850, "top": 608, "right": 1070, "bottom": 628}),
            ("Rot Y", {"left": 850, "top": 632, "right": 1070, "bottom": 652}),
            ("Rot Z", {"left": 850, "top": 656, "right": 1070, "bottom": 676}),
            ("Scale", {"left": 850, "top": 680, "right": 1070, "bottom": 700}),
            ("Swing Duration", {"left": 850, "top": 704, "right": 1070, "bottom": 724}),
        ]
        return [{"kind": "TOGGLE_MODULE", "settingName": "", "bounds": self.animations_enabled_bounds()}] + [
            {"kind": "SLIDER", "settingName": name, "bounds": bounds} for name, bounds in sliders
        ] + [
            {"kind": "TOGGLE_SETTING", "settingName": "Rotate-Only Swing", "bounds": self.animations_rotate_only_swing_bounds()},
            {"kind": "TOGGLE_SETTING", "settingName": "Cancel Re-Equip", "bounds": self.animations_cancel_re_equip_bounds()},
            {"kind": "TOGGLE_SETTING", "settingName": "Hide Hand", "bounds": self.animations_hide_hand_bounds()},
            {"kind": "TOGGLE_SETTING", "settingName": "Classic Click", "bounds": self.animations_classic_click_bounds()},
        ]

    @staticmethod
    def mob_esp_tracers_page_bounds() -> dict[str, int]:
        return {"left": 850, "top": 508, "right": 1070, "bottom": 528}

    @staticmethod
    def mob_esp_highlight_page_bounds() -> dict[str, int]:
        return {"left": 850, "top": 534, "right": 1070, "bottom": 554}

    @staticmethod
    def mob_esp_star_page_bounds() -> dict[str, int]:
        return {"left": 850, "top": 560, "right": 1070, "bottom": 580}

    @staticmethod
    def mob_esp_default_color_page_bounds() -> dict[str, int]:
        return {"left": 1002, "top": 612, "right": 1070, "bottom": 632}

    @staticmethod
    def mob_esp_tracer_color_page_bounds() -> dict[str, int]:
        return {"left": 1002, "top": 638, "right": 1070, "bottom": 658}

    @staticmethod
    def mob_esp_edit_filters_page_bounds() -> dict[str, int]:
        return {"left": 850, "top": 664, "right": 1070, "bottom": 684}

    # The Mob ESP Filters and Name Mappings pages list every filter or mapping, sorted, in a list area of the
    # client's height. They give the rows wholly or partly in that area, and the wheel moves the list three rows.
    MOB_PAGE_VIEWPORT = {"left": 790, "top": 468, "right": 1132, "bottom": 728}
    MOB_PAGE_ROW = 20
    MOB_PAGE_PICKER = 110
    MAPPING_PAGE_VIEWPORT = {"left": 812, "top": 399, "right": 1088, "bottom": 643}
    MAPPING_PAGE_ROW = 18
    PAGE_WHEEL_ROWS = 3

    @staticmethod
    def page_row_shown(viewport: dict[str, int], top: int, height: int) -> bool:
        return top + height >= viewport["top"] and top <= viewport["bottom"]

    @staticmethod
    def page_hit(entries: list[dict[str, Any]], viewport: dict[str, int], x: float, y: float) -> dict[str, Any] | None:
        """The page entry a click lands on. A click outside the list area reaches none of its rows."""
        if not inside(x, y, viewport):
            return None
        return next((entry for entry in entries if inside(x, y, entry["bounds"])), None)

    def mob_page_max_scroll(self) -> int:
        picker = self.MOB_PAGE_PICKER if self.mob_page_expanded in self.mob_name_filters else 0
        height = 44 + self.MOB_PAGE_ROW * len(self.mob_name_filters) + picker + 60
        return max(0, height - (self.MOB_PAGE_VIEWPORT["bottom"] - self.MOB_PAGE_VIEWPORT["top"]))

    def mob_filter_page_entries(self) -> list[dict[str, Any]]:
        viewport = self.MOB_PAGE_VIEWPORT
        top = viewport["top"] - self.mob_page_scroll
        entries: list[dict[str, Any]] = []
        if self.page_row_shown(viewport, top + 4, 16):
            entries.append({"kind": "ADD_MANUAL_NAME", "key": "", "bounds": {"left": 794, "top": top + 4, "right": 959, "bottom": top + 20}})
        y = top + 44
        for name in sorted(self.mob_name_filters, key=str.lower):
            if self.page_row_shown(viewport, y, self.MOB_PAGE_ROW):
                entries.append({"kind": "REMOVE_NAME", "key": name, "bounds": {"left": 1110, "top": y + 2, "right": 1128, "bottom": y + 18}})
                entries.append({"kind": "COLOR", "key": name, "bounds": {"left": 816, "top": y + 5, "right": 826, "bottom": y + 15}})
            y += self.MOB_PAGE_ROW
            if name == self.mob_page_expanded:
                if self.page_row_shown(viewport, y, self.MOB_PAGE_PICKER):
                    entries.append({"kind": "PICKER_CHROMA", "key": name, "bounds": {"left": 1040, "top": y + 88, "right": 1128, "bottom": y + 100}})
                y += self.MOB_PAGE_PICKER
        return entries

    def mob_esp_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "TOGGLE", "settingName": "Tracers", "bounds": self.mob_esp_tracers_page_bounds()},
            {"kind": "TOGGLE", "settingName": "Highlight", "bounds": self.mob_esp_highlight_page_bounds()},
            {"kind": "TOGGLE", "settingName": "Star Mobs", "bounds": self.mob_esp_star_page_bounds()},
            {"kind": "COLOR_PICK", "settingName": "Default ESP Color", "bounds": self.mob_esp_default_color_page_bounds()},
            {"kind": "COLOR_PICK", "settingName": "Tracer Color", "bounds": self.mob_esp_tracer_color_page_bounds()},
            {"kind": "NAV_FILTERS", "settingName": "Edit Filters", "bounds": self.mob_esp_edit_filters_page_bounds()},
        ]

    @staticmethod
    def hiders_no_hurt_camera_bounds() -> dict[str, int]:
        return {"left": 850, "top": 512, "right": 1090, "bottom": 532}

    @staticmethod
    def hiders_remove_fire_overlay_bounds() -> dict[str, int]:
        return {"left": 850, "top": 536, "right": 1090, "bottom": 556}

    @staticmethod
    def hiders_hide_entity_fire_bounds() -> dict[str, int]:
        return {"left": 850, "top": 560, "right": 1090, "bottom": 580}

    @staticmethod
    def hiders_disable_arrows_bounds() -> dict[str, int]:
        return {"left": 850, "top": 584, "right": 1090, "bottom": 604}

    @staticmethod
    def hiders_no_explosion_particles_bounds() -> dict[str, int]:
        return {"left": 850, "top": 608, "right": 1090, "bottom": 628}

    @staticmethod
    def hiders_disable_hunger_bar_bounds() -> dict[str, int]:
        return {"left": 850, "top": 632, "right": 1090, "bottom": 652}

    @staticmethod
    def hiders_hide_potion_effects_bounds() -> dict[str, int]:
        return {"left": 850, "top": 656, "right": 1090, "bottom": 676}

    @staticmethod
    def hiders_server_id_bounds() -> dict[str, int]:
        return {"left": 850, "top": 680, "right": 1090, "bottom": 700}

    @staticmethod
    def hiders_profile_id_bounds() -> dict[str, int]:
        return {"left": 850, "top": 776, "right": 1090, "bottom": 796}

    @staticmethod
    def hiders_remove_falling_blocks_bounds() -> dict[str, int]:
        return {"left": 850, "top": 704, "right": 1090, "bottom": 724}

    @staticmethod
    def hiders_remove_tab_ping_bounds() -> dict[str, int]:
        return {"left": 850, "top": 728, "right": 1090, "bottom": 748}

    @staticmethod
    def hiders_no_armor_bounds() -> dict[str, int]:
        return {"left": 850, "top": 752, "right": 1090, "bottom": 772}

    @staticmethod
    def no_armor_options() -> list[str]:
        return ["Off", "Self", "Others", "All"]

    def hiders_page_entries(self) -> list[dict[str, Any]]:
        settings = [
            ("No Hurt Camera", self.hiders_no_hurt_camera_bounds()),
            ("Remove Fire Overlay", self.hiders_remove_fire_overlay_bounds()),
            ("Hide Entity Fire", self.hiders_hide_entity_fire_bounds()),
            ("Disable Arrows", self.hiders_disable_arrows_bounds()),
            ("No Explosion Particles", self.hiders_no_explosion_particles_bounds()),
            ("Disable Hunger Bar", self.hiders_disable_hunger_bar_bounds()),
            ("Hide Potion Effects", self.hiders_hide_potion_effects_bounds()),
            ("Server ID Hider", self.hiders_server_id_bounds()),
            ("Profile ID Hider", self.hiders_profile_id_bounds()),
            ("Remove Falling Blocks", self.hiders_remove_falling_blocks_bounds()),
            ("Remove Tab Ping", self.hiders_remove_tab_ping_bounds()),
        ]
        return [{"kind": "TOGGLE", "settingName": name, "bounds": bounds} for name, bounds in settings] + [
            {"kind": "NO_ARMOR", "settingName": "Target", "bounds": self.hiders_no_armor_bounds()}
        ]

    @staticmethod
    def camera_freecam_bounds() -> dict[str, int]:
        return {"left": 850, "top": 512, "right": 958, "bottom": 532}

    @staticmethod
    def camera_speed_bounds() -> dict[str, int]:
        return {"left": 962, "top": 512, "right": 1070, "bottom": 532}

    @staticmethod
    def camera_freelook_bounds() -> dict[str, int]:
        return {"left": 850, "top": 564, "right": 958, "bottom": 584}

    @staticmethod
    def camera_distance_bounds() -> dict[str, int]:
        return {"left": 962, "top": 564, "right": 1070, "bottom": 584}

    @staticmethod
    def camera_disable_front_bounds() -> dict[str, int]:
        return {"left": 850, "top": 616, "right": 958, "bottom": 636}

    @staticmethod
    def camera_disable_back_bounds() -> dict[str, int]:
        return {"left": 962, "top": 616, "right": 1070, "bottom": 636}

    @staticmethod
    def camera_no_clip_bounds() -> dict[str, int]:
        return {"left": 850, "top": 642, "right": 1070, "bottom": 662}

    @staticmethod
    def camera_scroll_bounds() -> dict[str, int]:
        return {"left": 850, "top": 668, "right": 1070, "bottom": 688}

    @staticmethod
    def camera_reset_bounds() -> dict[str, int]:
        return {"left": 850, "top": 694, "right": 1070, "bottom": 714}

    @staticmethod
    def camera_f5_distance_bounds() -> dict[str, int]:
        return {"left": 850, "top": 720, "right": 1070, "bottom": 740}

    def camera_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "RUNTIME_TOGGLE", "settingName": "Freecam", "bounds": self.camera_freecam_bounds()},
            {"kind": "SLIDER", "settingName": "Speed", "bounds": self.camera_speed_bounds()},
            {"kind": "RUNTIME_TOGGLE", "settingName": "Freelook", "bounds": self.camera_freelook_bounds()},
            {"kind": "SLIDER", "settingName": "Distance", "bounds": self.camera_distance_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Disable Front Cam", "bounds": self.camera_disable_front_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Disable Back Cam", "bounds": self.camera_disable_back_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "No Third-Person Clipping", "bounds": self.camera_no_clip_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Scrolling Changes Distance", "bounds": self.camera_scroll_bounds()},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Reset F5 Scrolling", "bounds": self.camera_reset_bounds()},
            {"kind": "SLIDER", "settingName": "Camera Distance", "bounds": self.camera_f5_distance_bounds()},
        ]

    @staticmethod
    def cosmetic_custom_skin_bounds() -> dict[str, int]:
        return {"left": 850, "top": 512, "right": 998, "bottom": 532}

    @staticmethod
    def cosmetic_skin_config_bounds() -> dict[str, int]:
        return {"left": 1002, "top": 512, "right": 1070, "bottom": 532}

    @staticmethod
    def cosmetic_cape_bounds() -> dict[str, int]:
        return {"left": 850, "top": 538, "right": 998, "bottom": 558}

    @staticmethod
    def cosmetic_cape_config_bounds() -> dict[str, int]:
        return {"left": 1002, "top": 538, "right": 1070, "bottom": 558}

    @staticmethod
    def cosmetic_cone_bounds() -> dict[str, int]:
        return {"left": 850, "top": 564, "right": 998, "bottom": 584}

    @staticmethod
    def cosmetic_cone_config_bounds() -> dict[str, int]:
        return {"left": 1002, "top": 564, "right": 1070, "bottom": 584}

    @staticmethod
    def cosmetic_target_bounds() -> dict[str, int]:
        return {"left": 850, "top": 616, "right": 1070, "bottom": 636}

    @staticmethod
    def cosmetic_x_bounds() -> dict[str, int]:
        return {"left": 850, "top": 642, "right": 1070, "bottom": 662}

    @staticmethod
    def cosmetic_y_bounds() -> dict[str, int]:
        return {"left": 850, "top": 668, "right": 1070, "bottom": 688}

    @staticmethod
    def cosmetic_z_bounds() -> dict[str, int]:
        return {"left": 850, "top": 694, "right": 1070, "bottom": 714}

    def cosmetic_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "TOGGLE_SKIN", "settingName": "Custom Skin", "bounds": self.cosmetic_custom_skin_bounds()},
            {"kind": "NAV_CONFIG", "settingName": "SKIN", "bounds": self.cosmetic_skin_config_bounds()},
            {"kind": "TOGGLE_CAPE", "settingName": "Cape", "bounds": self.cosmetic_cape_bounds()},
            {"kind": "NAV_CONFIG", "settingName": "CAPE", "bounds": self.cosmetic_cape_config_bounds()},
            {"kind": "TOGGLE_CONE", "settingName": "Cone Hat", "bounds": self.cosmetic_cone_bounds()},
            {"kind": "NAV_CONFIG", "settingName": "CONE_HAT", "bounds": self.cosmetic_cone_config_bounds()},
            {"kind": "TARGET", "settingName": "Target", "bounds": self.cosmetic_target_bounds()},
            {"kind": "SLIDER", "settingName": "X", "bounds": self.cosmetic_x_bounds()},
            {"kind": "SLIDER", "settingName": "Y", "bounds": self.cosmetic_y_bounds()},
            {"kind": "SLIDER", "settingName": "Z", "bounds": self.cosmetic_z_bounds()},
        ]

    @staticmethod
    def skin_page_custom_bounds() -> dict[str, int]:
        return {"left": 370, "top": 195, "right": 590, "bottom": 215}

    @staticmethod
    def skin_page_self_bounds() -> dict[str, int]:
        return {"left": 370, "top": 221, "right": 590, "bottom": 241}

    @staticmethod
    def skin_page_others_bounds() -> dict[str, int]:
        return {"left": 370, "top": 247, "right": 590, "bottom": 267}

    @staticmethod
    def skin_page_open_folder_bounds() -> dict[str, int]:
        return {"left": 370, "top": 273, "right": 590, "bottom": 293}

    @staticmethod
    def skin_page_dropdown_button_bounds() -> dict[str, int]:
        return {"left": 370, "top": 299, "right": 590, "bottom": 315}

    @staticmethod
    def skin_dropdown_bounds() -> dict[str, int]:
        return {"left": 370, "top": 317, "right": 590, "bottom": 349}

    def skin_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "TOGGLE", "settingName": "Custom Skin", "bounds": self.skin_page_custom_bounds()},
            {"kind": "TOGGLE", "settingName": "Self", "bounds": self.skin_page_self_bounds()},
            {"kind": "TOGGLE", "settingName": "Others", "bounds": self.skin_page_others_bounds()},
            {"kind": "OPEN_FOLDER", "settingName": "Open Skin Folder", "bounds": self.skin_page_open_folder_bounds()},
            {"kind": "DROPDOWN", "settingName": "Skin", "bounds": self.skin_page_dropdown_button_bounds()},
        ]

    @staticmethod
    def cape_page_previous_bounds() -> dict[str, int]:
        return {"left": 856, "top": 580, "right": 886, "bottom": 598}

    @staticmethod
    def cape_page_next_bounds() -> dict[str, int]:
        return {"left": 1034, "top": 580, "right": 1064, "bottom": 598}

    @staticmethod
    def cape_page_open_folder_bounds() -> dict[str, int]:
        return {"left": 905, "top": 606, "right": 1015, "bottom": 624}

    @staticmethod
    def cone_page_slider_bounds(index: int) -> dict[str, int]:
        top = 503 + index * 26
        return {"left": 780, "top": top, "right": 946, "bottom": top + 20, "width": 166, "height": 20}

    @staticmethod
    def cone_page_input_bounds(index: int) -> dict[str, int]:
        top = 503 + index * 26
        return {"left": 950, "top": top, "right": 1000, "bottom": top + 20, "width": 50, "height": 20}

    @staticmethod
    def cone_page_dropdown_button_bounds() -> dict[str, int]:
        return {"left": 780, "top": 633, "right": 928, "bottom": 653, "width": 148, "height": 20}

    @staticmethod
    def cone_dropdown_bounds() -> dict[str, int]:
        return {"left": 780, "top": 655, "right": 928, "bottom": 687, "width": 148, "height": 32}

    @staticmethod
    def cone_page_open_folder_bounds() -> dict[str, int]:
        return {"left": 932, "top": 633, "right": 1000, "bottom": 653, "width": 68, "height": 20}

    @staticmethod
    def cone_number_bounds(index: int) -> dict[str, int]:
        top = 74 + index * 28
        return {"left": 562, "top": top, "right": 742, "bottom": top + 28}

    def cone_controls_state(self) -> dict[str, Any]:
        return {
            "sliders": [self.cone_page_slider_bounds(index) for index in range(5)],
            "inputs": [self.cone_page_input_bounds(index) for index in range(5)],
            "dropdownButton": self.cone_page_dropdown_button_bounds(),
            "dropdownBounds": self.cone_dropdown_bounds() if self.cone_dropdown_open else {"left": 0, "top": 0, "right": 0, "bottom": 0, "width": 0, "height": 0},
            "dropdownOpen": self.cone_dropdown_open,
            "dropdownItems": list(self.cone_available),
            "openFolder": self.cone_page_open_folder_bounds(),
            "editingIndex": self.cone_editing_index,
            "editBuffer": "",
        }

    def cone_slider_value(self, index: int, x: float) -> float:
        bounds = self.cone_page_slider_bounds(index)
        fraction = (x - bounds["left"]) / (bounds["right"] - bounds["left"])
        if index == 0:
            return 0.1 + fraction * 1.4
        if index == 1:
            return 0.05 + fraction * 0.75
        return fraction

    def cone_popup_slider_value(self, index: int, x: float) -> float:
        bounds = self.cone_number_bounds(index)
        fraction = (x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)
        if index == 0:
            return 0.1 + fraction * 1.4
        if index == 1:
            return 0.05 + fraction * 0.75
        if index == 2:
            return -1.5 + fraction * 2.0
        if index in {3, 4}:
            return fraction * 360.0
        return fraction

    def set_cone_value(self, index: int, value: float) -> None:
        if index == 0:
            self.cone_height = value
        elif index == 1:
            self.cone_radius = value
        elif index == 2:
            self.cone_y_offset = value
        elif index == 3:
            self.cone_rotation = value
        elif index == 4:
            self.cone_spin_speed = value

    @staticmethod
    def gui_style_text_pick_bounds() -> dict[str, int]:
        return {"left": 194, "top": 222, "right": 230, "bottom": 240}

    @staticmethod
    def color_picker_apply_bounds() -> dict[str, int]:
        return {"left": 316, "top": 411, "right": 412, "bottom": 429}

    @staticmethod
    def color_picker_chroma_bounds() -> dict[str, int]:
        return {"left": 416, "top": 371, "right": 490, "bottom": 389}

    @staticmethod
    def color_picker_fade_bounds() -> dict[str, int]:
        return {"left": 496, "top": 371, "right": 570, "bottom": 389}

    def color_picker_bounds(self) -> dict[str, dict[str, int]]:
        return {
            "modal": {"left": 300, "top": 156, "right": 660, "bottom": 444},
            "apply": self.color_picker_apply_bounds(),
            "chroma": self.color_picker_chroma_bounds(),
            "fade": self.color_picker_fade_bounds(),
        }

    @staticmethod
    def xray_bounds() -> dict[str, int]:
        return {"left": 10, "top": 54, "right": 138, "bottom": 74}

    @staticmethod
    def mob_bounds() -> dict[str, int]:
        return {"left": 10, "top": 74, "right": 138, "bottom": 94}

    @staticmethod
    def stalk_bounds() -> dict[str, int]:
        return {"left": 10, "top": 154, "right": 138, "bottom": 174}

    @staticmethod
    def inventory_hud_bounds() -> dict[str, int]:
        return {"left": 10, "top": 174, "right": 138, "bottom": 194}

    @staticmethod
    def custom_scoreboard_bounds() -> dict[str, int]:
        return {"left": 10, "top": 194, "right": 138, "bottom": 214}

    @staticmethod
    def nick_hider_bounds() -> dict[str, int]:
        return {"left": 430, "top": 54, "right": 558, "bottom": 74}

    @staticmethod
    def tracers_bounds() -> dict[str, int]:
        return {"left": 142, "top": 94, "right": 392, "bottom": 112}

    @staticmethod
    def opacity_bounds() -> dict[str, int]:
        return {"left": 142, "top": 94, "right": 392, "bottom": 122}

    @staticmethod
    def xray_extra_bounds() -> dict[str, int]:
        return {"left": 142, "top": 122, "right": 392, "bottom": 140}

    @staticmethod
    def xray_input_bounds() -> dict[str, int]:
        return {"left": 150, "top": 142, "right": 362, "bottom": 156}

    @staticmethod
    def xray_submit_bounds() -> dict[str, int]:
        return {"left": 366, "top": 142, "right": 384, "bottom": 156}

    @staticmethod
    def xray_barrier_remove_bounds() -> dict[str, int]:
        return {"left": 372, "top": 174, "right": 388, "bottom": 188}

    def default_color_bounds(self) -> dict[str, int]:
        if self.expanded_color:
            return {"left": 142, "top": 148, "right": 392, "bottom": 302}
        return {"left": 142, "top": 148, "right": 392, "bottom": 166}

    def default_color_chroma_bounds(self) -> dict[str, int]:
        bounds = self.default_color_bounds()
        sv_top = bounds["top"] + 18 + 6
        sv_bottom = sv_top + 100
        return {"left": bounds["right"] - 82, "top": sv_bottom + 6, "right": bounds["right"] - 8, "bottom": sv_bottom + 24}

    def stalk_color_bounds(self) -> dict[str, int]:
        top = 212 if self.expanded_stalk_target else 174
        if self.expanded_stalk_color:
            return {"left": 142, "top": top, "right": 392, "bottom": top + 154}
        return {"left": 142, "top": top, "right": 392, "bottom": top + 18}

    def stalk_color_chroma_bounds(self) -> dict[str, int]:
        bounds = self.stalk_color_bounds()
        sv_top = bounds["top"] + 18 + 6
        sv_bottom = sv_top + 100
        return {"left": bounds["right"] - 82, "top": sv_bottom + 6, "right": bounds["right"] - 8, "bottom": sv_bottom + 24}

    @staticmethod
    def mob_filters_extra_bounds() -> dict[str, int]:
        return {"left": 142, "top": 166, "right": 392, "bottom": 184}

    @staticmethod
    def mob_name_input_bounds() -> dict[str, int]:
        return {"left": 150, "top": 186, "right": 362, "bottom": 200}

    @staticmethod
    def mob_name_submit_bounds() -> dict[str, int]:
        return {"left": 366, "top": 186, "right": 384, "bottom": 200}

    @staticmethod
    def mob_type_input_bounds() -> dict[str, int]:
        return {"left": 150, "top": 204, "right": 362, "bottom": 218}

    @staticmethod
    def mob_type_submit_bounds() -> dict[str, int]:
        return {"left": 366, "top": 204, "right": 384, "bottom": 218}

    @staticmethod
    def mob_verifier_remove_bounds() -> dict[str, int]:
        return {"left": 372, "top": 236, "right": 388, "bottom": 250}

    @staticmethod
    def instance_bounds() -> dict[str, int]:
        return {"left": 10, "top": 234, "right": 138, "bottom": 254}

    @staticmethod
    def instance_title_bounds() -> dict[str, int]:
        return {"left": 142, "top": 254, "right": 300, "bottom": 272}

    @staticmethod
    def freecam_bounds() -> dict[str, int]:
        return {"left": 1010, "top": 54, "right": 1138, "bottom": 74}

    @staticmethod
    def freelook_bounds() -> dict[str, int]:
        return {"left": 1010, "top": 74, "right": 1138, "bottom": 94}

    @staticmethod
    def f5_bounds() -> dict[str, int]:
        return {"left": 1010, "top": 94, "right": 1138, "bottom": 114}

    @staticmethod
    def freecam_speed_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 74, "right": 1322, "bottom": 102}

    @staticmethod
    def freelook_distance_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 74, "right": 1322, "bottom": 102}

    @staticmethod
    def f5_disable_front_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 74, "right": 1322, "bottom": 92}

    @staticmethod
    def f5_disable_back_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 92, "right": 1322, "bottom": 110}

    @staticmethod
    def f5_no_clip_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 110, "right": 1322, "bottom": 128}

    @staticmethod
    def f5_scroll_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 128, "right": 1322, "bottom": 146}

    @staticmethod
    def f5_reset_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 146, "right": 1322, "bottom": 164}

    @staticmethod
    def f5_distance_bounds() -> dict[str, int]:
        return {"left": 1142, "top": 164, "right": 1322, "bottom": 192}

    @staticmethod
    def no_armor_bounds() -> dict[str, int]:
        return {"left": 220, "top": 54, "right": 348, "bottom": 74}

    @staticmethod
    def cape_bounds() -> dict[str, int]:
        return {"left": 830, "top": 54, "right": 958, "bottom": 74}

    @staticmethod
    def cone_hat_bounds() -> dict[str, int]:
        return {"left": 830, "top": 74, "right": 958, "bottom": 94}

    @staticmethod
    def custom_skin_bounds() -> dict[str, int]:
        return {"left": 830, "top": 94, "right": 958, "bottom": 114}

    @staticmethod
    def player_size_bounds() -> dict[str, int]:
        return {"left": 830, "top": 114, "right": 958, "bottom": 134}

    @staticmethod
    def no_armor_target_bounds() -> dict[str, int]:
        return {"left": 352, "top": 74, "right": 532, "bottom": 92}

    @staticmethod
    def no_armor_options() -> list[str]:
        return ["Off", "Self", "Others", "All"]

    @staticmethod
    def player_size_options() -> list[str]:
        return ["Self", "Real Players", "All"]

    @staticmethod
    def stalk_extra_bounds() -> dict[str, int]:
        return {"left": 142, "top": 174, "right": 392, "bottom": 192}

    @staticmethod
    def stalk_input_bounds() -> dict[str, int]:
        return {"left": 150, "top": 194, "right": 362, "bottom": 208}

    @staticmethod
    def stalk_submit_bounds() -> dict[str, int]:
        return {"left": 366, "top": 194, "right": 384, "bottom": 208}

    @staticmethod
    def name_mappings_extra_bounds() -> dict[str, int]:
        return {"left": 562, "top": 74, "right": 812, "bottom": 92}

    @staticmethod
    def name_mapping_original_bounds() -> dict[str, int]:
        return {"left": 570, "top": 94, "right": 662, "bottom": 108}

    @staticmethod
    def name_mapping_fake_bounds() -> dict[str, int]:
        return {"left": 682, "top": 94, "right": 774, "bottom": 108}

    @staticmethod
    def name_mapping_save_bounds() -> dict[str, int]:
        return {"left": 788, "top": 94, "right": 804, "bottom": 108}

    @staticmethod
    def name_mapping_remove_bounds() -> dict[str, int]:
        return {"left": 794, "top": 126, "right": 810, "bottom": 140}

    @staticmethod
    def inventory_hud_layout_bounds() -> dict[str, int]:
        return {"left": 142, "top": 194, "right": 322, "bottom": 212}

    @staticmethod
    def cape_image_bounds() -> dict[str, int]:
        return {"left": 562, "top": 94, "right": 742, "bottom": 112}

    @staticmethod
    def cape_open_folder_bounds() -> dict[str, int]:
        return {"left": 562, "top": 112, "right": 742, "bottom": 130}

    @staticmethod
    def cone_image_bounds() -> dict[str, int]:
        return {"left": 562, "top": 214, "right": 742, "bottom": 232}

    @staticmethod
    def cone_open_folder_bounds() -> dict[str, int]:
        return {"left": 562, "top": 232, "right": 742, "bottom": 250}

    @staticmethod
    def skin_self_bounds() -> dict[str, int]:
        return {"left": 562, "top": 74, "right": 742, "bottom": 92}

    @staticmethod
    def skin_others_bounds() -> dict[str, int]:
        return {"left": 562, "top": 92, "right": 742, "bottom": 110}

    @staticmethod
    def skin_image_bounds() -> dict[str, int]:
        return {"left": 562, "top": 110, "right": 742, "bottom": 128}

    @staticmethod
    def skin_open_folder_bounds() -> dict[str, int]:
        return {"left": 562, "top": 128, "right": 742, "bottom": 146}

    @staticmethod
    def player_size_target_bounds() -> dict[str, int]:
        return {"left": 562, "top": 74, "right": 742, "bottom": 92}

    @staticmethod
    def player_size_x_bounds() -> dict[str, int]:
        return {"left": 562, "top": 92, "right": 742, "bottom": 120}

    @staticmethod
    def player_size_y_bounds() -> dict[str, int]:
        return {"left": 562, "top": 120, "right": 742, "bottom": 148}

    @staticmethod
    def player_size_z_bounds() -> dict[str, int]:
        return {"left": 562, "top": 148, "right": 742, "bottom": 176}

    @staticmethod
    def nick_hider_player_size_bounds() -> dict[str, int]:
        return {"left": 850, "top": 621, "right": 1070, "bottom": 641}

    @staticmethod
    def nick_hider_edit_names_bounds() -> dict[str, int]:
        return {"left": 850, "top": 593, "right": 957, "bottom": 613}

    def nick_hider_page_entries(self) -> list[dict[str, Any]]:
        return [
            {"kind": "TOGGLE", "bounds": {"left": 850, "top": 565, "right": 1070, "bottom": 585}},
            {"kind": "EDIT_NAMES", "bounds": self.nick_hider_edit_names_bounds()},
            {"kind": "RELOAD_NAMES", "bounds": {"left": 963, "top": 593, "right": 1070, "bottom": 613}},
            {"kind": "PLAYER_SIZE", "bounds": self.nick_hider_player_size_bounds()},
        ]

    def mapping_page_max_scroll(self) -> int:
        height = 38 + self.MAPPING_PAGE_ROW * len(self.nick_name_mappings) + 46
        return max(0, height - (self.MAPPING_PAGE_VIEWPORT["bottom"] - self.MAPPING_PAGE_VIEWPORT["top"]))

    def name_mapping_page_entries(self) -> list[dict[str, Any]]:
        viewport = self.MAPPING_PAGE_VIEWPORT
        top = viewport["top"] - self.mapping_page_scroll
        entries: list[dict[str, Any]] = []
        if self.page_row_shown(viewport, top, 16):
            entries.append({"kind": "ADD_MANUAL", "realName": "", "bounds": {"left": 816, "top": top, "right": 1084, "bottom": top + 16}})
        y = top + 38
        for real_name in sorted(self.nick_name_mappings, key=str.lower):
            if self.page_row_shown(viewport, y, 16):
                entries.append({"kind": "REMOVE", "realName": real_name, "bounds": {"left": 1062, "top": y, "right": 1078, "bottom": y + 16}})
                entries.append({"kind": "REVEAL", "realName": real_name, "bounds": {"left": 830, "top": y + 4, "right": 1030, "bottom": y + 13}})
            y += self.MAPPING_PAGE_ROW
        return entries

    @staticmethod
    def player_size_page_toggle_bounds() -> dict[str, int]:
        return {"left": 840, "top": 551, "right": 1080, "bottom": 569}

    @staticmethod
    def player_size_page_target_bounds() -> dict[str, int]:
        return {"left": 840, "top": 597, "right": 1080, "bottom": 615}

    @staticmethod
    def player_size_page_x_bounds() -> dict[str, int]:
        return {"left": 840, "top": 620, "right": 1080, "bottom": 638}

    @staticmethod
    def player_size_page_y_bounds() -> dict[str, int]:
        return {"left": 840, "top": 643, "right": 1080, "bottom": 661}

    @staticmethod
    def player_size_page_z_bounds() -> dict[str, int]:
        return {"left": 840, "top": 666, "right": 1080, "bottom": 684}

    @staticmethod
    def player_size_page_scale_value(bounds: dict[str, int], x: float) -> float:
        return -1.0 + ((x - (bounds["left"] + 8)) / (bounds["right"] - bounds["left"] - 16)) * 6.0

    def player_size_page_rows(self) -> list[dict[str, Any]]:
        return [
            {"label": f"Player Size: {'ON' if self.player_size_enabled else 'OFF'}", "kind": "BUTTON", "bounds": self.player_size_page_toggle_bounds()},
            {"label": "Player Size", "kind": "HEADER", "bounds": {"left": 840, "top": 574, "right": 1080, "bottom": 592}},
            {"label": f"Target: {self.player_size_target}", "kind": "BUTTON", "bounds": self.player_size_page_target_bounds()},
            {"label": f"Size X: {self.player_scale_x:.1f}", "kind": "BUTTON", "bounds": self.player_size_page_x_bounds()},
            {"label": f"Size Y: {self.player_scale_y:.1f}", "kind": "BUTTON", "bounds": self.player_size_page_y_bounds()},
            {"label": f"Size Z: {self.player_scale_z:.1f}", "kind": "BUTTON", "bounds": self.player_size_page_z_bounds()},
        ]

    def xray_popup(self) -> dict[str, Any]:
        xray_entries = []
        if self.expanded_xray_blocks:
            xray_entries.extend([
                {"block": "", "add": True, "action": "XRAY_ADD_BLOCK", "submit": False, "bounds": self.xray_input_bounds()},
                {"block": "", "add": True, "action": "XRAY_ADD_BLOCK", "submit": True, "bounds": self.xray_submit_bounds()},
            ])
            if "minecraft:barrier" in self.xray_opaque_blocks and self.xray_row_listed("minecraft:barrier"):
                xray_entries.append({"block": "minecraft:barrier", "add": False, "action": None, "submit": False, "bounds": self.xray_barrier_remove_bounds()})
        return {
            "displayName": "X-Ray",
            "expandedExtra": "XRAY_BLOCKS" if self.expanded_xray_blocks else None,
            "actionInput": self.active_action_input,
            "actionInputBuffer": self.action_input_buffer if self.active_action_input is not None else None,
            "entries": [{"settingName": "Opacity", "value": self.xray_opacity, "bounds": self.opacity_bounds()}],
            "extraEntries": [] if self.omit_xray_extra else [{"label": "Edit Blocks", "bounds": self.xray_extra_bounds()}],
            "xrayEntries": xray_entries,
        }

    def mob_popup(self) -> dict[str, Any]:
        mob_entries = []
        if self.expanded_mob_filters:
            mob_entries.extend([
                {"key": "", "kind": "ADD_MANUAL_NAME", "submit": False, "bounds": self.mob_name_input_bounds()},
                {"key": "", "kind": "ADD_MANUAL_NAME", "submit": True, "bounds": self.mob_name_submit_bounds()},
                {"key": "", "kind": "ADD_MANUAL_TYPE", "submit": False, "bounds": self.mob_type_input_bounds()},
                {"key": "", "kind": "ADD_MANUAL_TYPE", "submit": True, "bounds": self.mob_type_submit_bounds()},
            ])
            verifier_mob = self.temp_entry(self.mob_name_filters, "FloydVerifierMob")
            if verifier_mob is not None and self.mob_row_listed(verifier_mob):
                mob_entries.append({"key": verifier_mob, "kind": "REMOVE_NAME", "submit": False, "bounds": self.mob_verifier_remove_bounds()})
        return {
            "displayName": "Mob ESP",
            "expandedExtra": "MOB_FILTERS" if self.expanded_mob_filters else None,
            "actionInput": self.active_action_input,
            "actionInputBuffer": self.action_input_buffer if self.active_action_input is not None else None,
            "entries": [
                {"settingName": "Tracers", "value": self.mob_tracers, "bounds": self.tracers_bounds()},
                {"settingName": "Highlight", "value": self.mob_highlight, "options": ["Outline", "Box", "None"], "bounds": self.unclicked_bounds(0)},
                {"settingName": "Outline Look", "value": "Glow", "bounds": self.unclicked_bounds(1)},
                {"settingName": "Glow Strength", "value": 1.0, "bounds": self.unclicked_bounds(2)},
                {"settingName": "Display", "value": "Overhead", "bounds": self.unclicked_bounds(3)},
                {"settingName": "Show Health", "value": True, "bounds": self.unclicked_bounds(4)},
                {"settingName": "Show Equipment", "value": False, "bounds": self.unclicked_bounds(5)},
                {"settingName": "Overhead Scale", "value": 1.0, "bounds": self.unclicked_bounds(6)},
                {"settingName": "Border = ESP Color", "value": False, "bounds": self.unclicked_bounds(7)},
                {"settingName": "Star Mobs", "value": False, "bounds": self.unclicked_bounds(8)},
                {
                    "settingName": "Default ESP Color",
                    "value": "#FFFFFFFF",
                    "chroma": self.mob_default_chroma,
                    "bounds": self.default_color_bounds(),
                },
                {"settingName": "Tracer Color", "value": "#FFFFFFFF", "chroma": self.stalk_chroma, "bounds": self.unclicked_bounds(9)},
            ],
            "extraEntries": [{"label": "Edit Filters", "bounds": self.mob_filters_extra_bounds()}],
            "mobFilterEntries": mob_entries,
        }

    def stalk_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Stalk Player",
            "expandedExtra": "STALK_TARGET" if self.expanded_stalk_target else None,
            "actionInput": self.active_action_input,
            "actionInputBuffer": self.action_input_buffer if self.active_action_input is not None else None,
            "entries": [
                {
                    "settingName": "Tracer Color",
                    "value": "#FFFFFFFF",
                    "chroma": self.stalk_chroma,
                    "bounds": self.stalk_color_bounds(),
                }
            ],
            "extraEntries": [{"label": f"Target: {self.stalk_target or '<none>'}", "bounds": self.stalk_extra_bounds()}],
            "playerEntries": [
                {"target": None, "submit": False, "bounds": self.stalk_input_bounds()},
                {"target": None, "submit": True, "bounds": self.stalk_submit_bounds()},
            ] if self.expanded_stalk_target else [],
        }

    def nick_hider_popup(self) -> dict[str, Any]:
        name_entries = []
        if self.expanded_name_mappings:
            name_entries.extend([
                {"realName": "", "kind": "ADD_MANUAL_ORIGINAL", "bounds": self.name_mapping_original_bounds()},
                {"realName": "", "kind": "ADD_MANUAL_FAKE", "bounds": self.name_mapping_fake_bounds()},
                {"realName": "", "kind": "ADD_MANUAL_SAVE", "bounds": self.name_mapping_save_bounds()},
            ])
            verifier_real = self.temp_entry(self.nick_name_mappings, "FloydVerifierReal")
            if verifier_real is not None and self.mapping_row_listed(verifier_real):
                name_entries.append({"realName": verifier_real, "kind": "REMOVE", "bounds": self.name_mapping_remove_bounds()})
        return {
            "displayName": "Nick Hider",
            "expandedExtra": "NAME_MAPPINGS" if self.expanded_name_mappings else None,
            "mappingInput": {
                "original": self.mapping_original_buffer,
                "fake": self.mapping_fake_buffer,
                "focused": self.mapping_focused_field,
            },
            "entries": [
                {
                    "settingName": "Default Nick",
                    "value": "George Floyd",
                    "bounds": {"left": 562, "top": 132 if self.expanded_name_mappings else 94, "right": 742, "bottom": 150 if self.expanded_name_mappings else 112},
                }
            ],
            "extraEntries": [
                {"label": "Edit Names", "bounds": self.name_mappings_extra_bounds()},
                {"label": "Reload Names", "bounds": {"left": 562, "top": 132, "right": 812, "bottom": 150}},
            ],
            "nameMappingEntries": name_entries,
        }

    def inventory_hud_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Inventory HUD",
            "entries": [],
            "extraEntries": [{"label": "Edit Layout", "bounds": self.inventory_hud_layout_bounds()}],
        }

    def custom_scoreboard_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Custom Scoreboard",
            "entries": [],
            "extraEntries": [{"label": "Edit Layout", "bounds": self.inventory_hud_layout_bounds()}],
        }

    def instance_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Instance Name",
            "entries": [
                {
                    "settingName": "Instance Title",
                    "value": self.instance_title,
                    "bounds": self.instance_title_bounds(),
                }
            ],
            "extraEntries": [],
        }

    def freecam_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Freecam",
            "entries": [
                {"settingName": "Speed", "value": self.camera_speed, "bounds": self.freecam_speed_bounds()},
            ],
            "extraEntries": [],
        }

    def freelook_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Freelook",
            "entries": [
                {"settingName": "Distance", "value": self.freelook_distance, "bounds": self.freelook_distance_bounds()},
            ],
            "extraEntries": [],
        }

    def f5_popup(self) -> dict[str, Any]:
        return {
            "displayName": "F5 Customizer",
            "entries": [
                {"settingName": "Disable Front Cam", "value": self.f5_disable_front, "bounds": self.f5_disable_front_bounds()},
                {"settingName": "Disable Back Cam", "value": self.f5_disable_back, "bounds": self.f5_disable_back_bounds()},
                {"settingName": "No Third-Person Clipping", "value": self.f5_no_clip, "bounds": self.f5_no_clip_bounds()},
                {"settingName": "Scrolling Changes Distance", "value": self.f5_scroll_enabled, "bounds": self.f5_scroll_bounds()},
                {"settingName": "Reset F5 Scrolling", "value": self.f5_reset_on_toggle, "bounds": self.f5_reset_bounds()},
                {"settingName": "Camera Distance", "value": self.f5_distance, "bounds": self.f5_distance_bounds()},
            ],
            "extraEntries": [],
        }

    def no_armor_popup(self) -> dict[str, Any]:
        return {
            "displayName": "No Armor",
            "entries": [
                {
                    "settingName": "Target",
                    "value": self.no_armor_target,
                    "options": self.no_armor_options(),
                    "bounds": self.no_armor_target_bounds(),
                }
            ],
            "extraEntries": [],
        }

    def player_size_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Player Size",
            "entries": [
                {
                    "settingName": "Target",
                    "value": self.player_size_target,
                    "options": self.player_size_options(),
                    "bounds": self.player_size_target_bounds(),
                },
                {
                    "settingName": "X",
                    "value": self.player_scale_x,
                    "bounds": self.player_size_x_bounds(),
                },
                {
                    "settingName": "Y",
                    "value": self.player_scale_y,
                    "bounds": self.player_size_y_bounds(),
                },
                {
                    "settingName": "Z",
                    "value": self.player_scale_z,
                    "bounds": self.player_size_z_bounds(),
                },
            ],
            "extraEntries": [],
        }

    def cape_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Cape",
            "entries": [
                {
                    "settingName": "Image",
                    "value": self.cape_selected,
                    "options": list(self.cape_available),
                    "bounds": self.cape_image_bounds(),
                },
                {
                    "settingName": "Open Cape Folder",
                    "value": None,
                    "bounds": self.cape_open_folder_bounds(),
                },
            ],
            "extraEntries": [],
        }

    def cone_hat_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Cone Hat",
            "entries": [
                {"settingName": "Height", "value": self.cone_height, "bounds": self.cone_number_bounds(0)},
                {"settingName": "Radius", "value": self.cone_radius, "bounds": self.cone_number_bounds(1)},
                {"settingName": "Y Offset", "value": self.cone_y_offset, "bounds": self.cone_number_bounds(2)},
                {"settingName": "Rotation", "value": self.cone_rotation, "bounds": self.cone_number_bounds(3)},
                {"settingName": "Spin Speed", "value": self.cone_spin_speed, "bounds": self.cone_number_bounds(4)},
                {
                    "settingName": "Image",
                    "value": self.cone_selected,
                    "options": list(self.cone_available),
                    "bounds": self.cone_image_bounds(),
                },
                {
                    "settingName": "Open Cone Folder",
                    "value": None,
                    "bounds": self.cone_open_folder_bounds(),
                },
            ],
            "extraEntries": [],
        }

    def custom_skin_popup(self) -> dict[str, Any]:
        return {
            "displayName": "Custom Skin",
            "entries": [
                {
                    "settingName": "Self",
                    "value": self.skin_self,
                    "bounds": self.skin_self_bounds(),
                },
                {
                    "settingName": "Others",
                    "value": self.skin_others,
                    "bounds": self.skin_others_bounds(),
                },
                {
                    "settingName": "Skin",
                    "value": self.skin_selected,
                    "options": list(self.skin_available),
                    "bounds": self.skin_image_bounds(),
                },
                {
                    "settingName": "Open Skin Folder",
                    "value": None,
                    "bounds": self.skin_open_folder_bounds(),
                },
            ],
            "extraEntries": [],
        }


class OldFloydRouteClient(FakeClient):
    """The pre-fix fake: /screen floyd opened the legacy hub and the legacy routes did not exist."""

    def post(self, path: str, payload: dict[str, Any]) -> dict[str, Any]:
        if path == "/screen" and payload.get("screen") in ("legacyhub", "legacybrowser"):
            return {"ok": False, "error": "unknown_screen"}
        if path == "/screen" and payload.get("screen") == "floyd":
            result = super().post(path, {"screen": "legacyhub"})
            self.screen = "com.odtheking.odin.clickgui.LegacyFloydClickGUI"
            return result
        return super().post(path, payload)


class IdHidersOnRenderClient(FakeClient):
    """A Render page that still draws the ID hider switches it used to."""

    def render_page_entries(self) -> list[dict[str, Any]]:
        return super().render_page_entries() + [
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Server ID Hider", "bounds": {"left": 360, "top": 400, "right": 600, "bottom": 418}},
            {"kind": "BOOLEAN_TOGGLE", "settingName": "Profile ID Hider", "bounds": {"left": 360, "top": 423, "right": 600, "bottom": 441}},
        ]


class IdHidersMissingFromHidersClient(FakeClient):
    """A Hiders page that lacks the ID hider modules."""

    def hiders_page_entries(self) -> list[dict[str, Any]]:
        return [entry for entry in super().hiders_page_entries() if entry["settingName"] not in ("Server ID Hider", "Profile ID Hider")]


class ListPageClient:
    """A Name Mappings page with one row, Target's, `row_top` pixels below the top of its 100-pixel list area at
    scroll 0. The page gives the row while any of it is in the list area; the wheel moves the list 60 pixels, as far
    as `max_scroll`."""

    VIEWPORT = {"left": 0, "top": 100, "right": 300, "bottom": 200}

    def __init__(self, row_top: int, scroll: int, max_scroll: int) -> None:
        self.row_top = row_top
        self.scroll = scroll
        self.max_scroll = max_scroll
        self.wheel: list[int] = []

    def get(self, path: str) -> dict[str, Any]:
        top = self.VIEWPORT["top"] + self.row_top - self.scroll
        shown = top + 20 >= self.VIEWPORT["top"] and top <= self.VIEWPORT["bottom"]
        bounds = {"left": 260, "top": top, "right": 280, "bottom": top + 20}
        entries = [{"kind": "REMOVE", "realName": "Target", "bounds": bounds}] if shown else []
        return {
            "legacyGui": {
                "screen": {"left": 0, "top": 0, "right": 1920, "bottom": 1080},
                "nameMappingEditor": {"entries": entries, "scroll": self.scroll, "viewport": dict(self.VIEWPORT)},
            }
        }

    def post(self, path: str, payload: dict[str, Any]) -> dict[str, Any]:
        amount = int(payload["verticalAmount"])
        self.wheel.append(amount)
        self.scroll = max(0, min(self.max_scroll, self.scroll - amount * 60))
        return {"ok": True, "handled": True}


class CompactListPageClient:
    """A list page on a 427x240 screen (854x480 at GUI scale 2), laid out as the client laid it out before it cut its
    lists to the screen: the panel is taller than the screen, so the list area it reports runs past the screen's
    bottom edge. The page lists `rows` rows `row_spacing` pixels apart, the first `first_row` pixels below the top of
    the list area at scroll 0, and gives a row's entries (from `row_entries`) while any of the row is in the list
    area. The wheel moves the list three rows, until the last row reaches the bottom of the list area. Like the
    bridge, it scales a point in window pixels (854x480) to the GUI and refuses a press or wheel turn off the screen."""

    SCREEN = {"left": 0, "top": 0, "right": 427, "bottom": 240}
    WINDOW = {"width": 854, "height": 480}
    PRESS_EVENTS = ("click", "down", "press", "scroll", "wheel")

    def __init__(
        self,
        editor: str,
        viewport: dict[str, int],
        first_row: int,
        row_spacing: int,
        row_entries: Callable[[int, int], list[dict[str, Any]]],
        rows: int = 70,
    ) -> None:
        self.editor = editor
        self.viewport = viewport
        self.first_row = first_row
        self.row_spacing = row_spacing
        self.row_entries = row_entries
        self.rows = rows
        self.scroll = 0
        self.wheel_turns = 0

    def max_scroll(self) -> int:
        return max(0, self.first_row + self.rows * self.row_spacing - (self.viewport["bottom"] - self.viewport["top"]))

    def get(self, path: str) -> dict[str, Any]:
        entries: list[dict[str, Any]] = []
        for index in range(self.rows):
            y = self.viewport["top"] + self.first_row + index * self.row_spacing - self.scroll
            if y + self.row_spacing >= self.viewport["top"] and y <= self.viewport["bottom"]:
                entries.extend(self.row_entries(index, y))
        return {
            "legacyGui": {
                "screen": dict(self.SCREEN),
                self.editor: {"entries": entries, "scroll": self.scroll, "viewport": dict(self.viewport)},
            }
        }

    def post(self, path: str, payload: dict[str, Any]) -> dict[str, Any]:
        # As the bridge does: a point not given in GUI coordinates is in window pixels and is scaled to the GUI, and
        # only a press or wheel turn has to be on the screen, which ends before its right and bottom edges.
        event = "click" if payload.get("event") is None else payload["event"]
        space = payload.get("coordinateSpace") if payload.get("coordinateSpace") is not None else payload.get("space")
        x, y = float(payload["x"]), float(payload["y"])
        if str(space).lower() not in ("gui", "scaled"):
            x, y = x * self.SCREEN["right"] / self.WINDOW["width"], y * self.SCREEN["bottom"] / self.WINDOW["height"]
        if event in self.PRESS_EVENTS and not (0 <= x < self.SCREEN["right"] and 0 <= y < self.SCREEN["bottom"]):
            body = json.dumps({"ok": False, "error": "point_off_screen"}, indent=2)
            raise SystemExit(f"POST {path} failed with HTTP 400: {body}")
        if event in ("scroll", "wheel"):
            self.wheel_turns += 1
            step = 3 * self.row_spacing * int(payload["verticalAmount"])
            self.scroll = max(0, min(self.max_scroll(), self.scroll - step))
        return {"ok": True, "handled": True}


class StockCompactBrowserClient:
    """The module browser at 427x240 (854x480 at GUI scale 2): Render is expanded and Theme's header, drawn
    after it, covers the lower part of Render's rows."""

    PANELS = {
        # category: (header bounds, collapsed, rows)
        "Render": ({"left": 10, "top": 30, "right": 155, "bottom": 54}, False, ("X-Ray", "Mob ESP")),
        "HUD": ({"left": 165, "top": 30, "right": 300, "bottom": 54}, True, ()),
        "Theme": ({"left": 10, "top": 60, "right": 126, "bottom": 84}, True, ()),
    }

    def __init__(self) -> None:
        self.clicks: list[dict[str, Any]] = []

    def get(self, path: str) -> dict[str, Any]:
        assert path == "/state"
        headers = [{"category": name, "bounds": bounds, "collapsed": collapsed, "scroll": 0} for name, (bounds, collapsed, _rows) in self.PANELS.items()]
        entries = [
            {"category": name, "displayName": label, "bounds": self.row_bounds(name, index)}
            for name, (_bounds, collapsed, rows) in self.PANELS.items()
            if not collapsed
            for index, label in enumerate(rows)
        ]
        return {"legacyGui": {"moduleBrowser": {"headers": headers, "entries": entries}}}

    def post(self, path: str, payload: dict[str, Any]) -> dict[str, Any]:
        assert path == "/mouse"
        self.clicks.append(payload)
        return {"ok": True, "handled": True}

    def row_bounds(self, category: str, index: int) -> dict[str, int]:
        header = self.PANELS[category][0]
        return {"left": header["left"], "top": header["bottom"] + 20 * index, "right": header["right"], "bottom": header["bottom"] + 20 * (index + 1)}

    def hit(self, x: float, y: float) -> tuple[str, str, str | None] | None:
        """What the legacy browser gives a click at (x, y): the panel drawn last whose area holds the point."""
        for name in reversed(list(self.PANELS)):
            header, collapsed, rows = self.PANELS[name]
            bottom = header["bottom"] + (0 if collapsed else 20 * len(rows))
            if header["left"] <= x <= header["right"] and header["top"] <= y <= bottom:
                if y <= header["bottom"]:
                    return name, "header", None
                return name, "row", rows[int((y - header["bottom"]) // 20)]
        return None


def inside(x: float, y: float, rect: dict[str, int]) -> bool:
    return rect["left"] <= x <= rect["right"] and rect["top"] <= y <= rect["bottom"]


def java_upper(char: str) -> str:
    """Character.toUpperCase: the one-character uppercase, or the character itself when it has none."""
    upper = char.upper()
    return upper if len(upper) == 1 else char


def java_lower(char: str) -> str:
    """Character.toLowerCase. Only İ lower-cases to two characters (i and a combining dot); its one-character
    lowercase is i."""
    if char == "\u0130":
        return "i"
    lower = char.lower()
    return lower if len(lower) == 1 else char


def java_equals_ignore_case(first: str, second: str) -> bool:
    """String.equalsIgnoreCase, as Kotlin's equals and contains with ignoreCase compare each pair of characters:
    equal, equal upper-cased, or equal lower-cased after that."""
    return len(first) == len(second) and all(
        a == b or java_upper(a) == java_upper(b) or java_lower(java_upper(a)) == java_lower(java_upper(b))
        for a, b in zip(first, second)
    )


def java_contains_ignore_case(text: str, part: str) -> bool:
    return any(java_equals_ignore_case(text[start:start + len(part)], part) for start in range(len(text) - len(part) + 1))


if __name__ == "__main__":
    unittest.main()
