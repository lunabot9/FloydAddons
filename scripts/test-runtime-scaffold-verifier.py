#!/usr/bin/env python3
"""Offline tests for verify-runtime-scaffold.py."""

from __future__ import annotations

import ast
import copy
import importlib.util
import json
import re
import unittest
from pathlib import Path


def load_verifier():
    path = Path(__file__).with_name("verify-runtime-scaffold.py")
    spec = importlib.util.spec_from_file_location("runtime_scaffold_verifier", path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Could not load {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


VERIFIER = load_verifier()


class RuntimeScaffoldVerifierTest(unittest.TestCase):
    def setUp(self) -> None:
        self.verifier = VERIFIER

    def test_accepts_the_runtime_catalog_on_every_supported_minecraft_version(self) -> None:
        for version in ("26.1.2", "26.2", "26.3"):
            with self.subTest(version=version):
                runtime = state()
                runtime["scaffold"]["minecraftVersion"] = version
                proof = self.verifier.verify_runtime_state(health(), runtime, 38765)
                self.assertEqual(True, proof["health"]["ok"])
                self.assertEqual(72, proof["moduleCount"])
                self.assertEqual(10, proof["categoryCount"])
                self.assertEqual(version, proof["scaffold"]["minecraftVersion"])
                self.assertEqual("gg.floyd.FloydAddonsMod", proof["scaffold"]["entrypoint"])
                self.assertEqual(
                    ["Render", "HUD", "Theme", "Hiders", "Cosmetic", "Camera", "PvP", "QoL", "Misc", "Agent"],
                    proof["activeCategories"],
                )
                self.assertEqual(["Companion"], proof["categories"]["Agent"])

    def test_the_catalog_contract_matches_the_menu_layout(self) -> None:
        catalog = self.verifier.load_catalog()
        hidden = [module["name"] for category in catalog for module in category["modules"] if not module["visibleInGui"]]
        self.assertEqual(["UI Theme", "Floyd GUI", "Taskbar Icon"], hidden)
        self.assertEqual(72, sum(len(category["modules"]) for category in catalog))

    def test_expects_the_version_this_checkout_builds(self) -> None:
        properties = Path(__file__).resolve().parent.parent / "gradle.properties"
        declared = next(
            line.split("=", 1)[1].strip()
            for line in properties.read_text(encoding="utf-8").splitlines()
            if line.split("=", 1)[0].strip() == "mod_version"
        )
        self.assertEqual(declared, self.verifier.expected_scaffold()["version"])

    def test_rejects_the_old_odin_scaffold_state(self) -> None:
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), odin_state(), 38765)
        message = str(raised.exception)
        self.assertIn("moduleCount expected 72, got 16", message)
        self.assertIn("scaffold.entrypoint", message)
        self.assertIn("scaffold.minecraftVersion", message)
        self.assertIn("categories expected", message)

    def test_rejects_wrong_minecraft_version(self) -> None:
        bad = state()
        bad["scaffold"]["minecraftVersion"] = "1.21.11"
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("scaffold.minecraftVersion", str(raised.exception))

    def test_rejects_missing_category(self) -> None:
        bad = state()
        bad["modules"]["categories"] = [
            category for category in bad["modules"]["categories"] if category["name"] != "Hiders"
        ]
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("categories expected", str(raised.exception))

    def test_rejects_a_module_in_the_wrong_category(self) -> None:
        bad = state()
        categories = {category["name"]: category for category in bad["modules"]["categories"]}
        moved = categories["Hiders"]["modules"].pop()
        categories["Misc"]["modules"].append(moved)
        for category in (categories["Hiders"], categories["Misc"]):
            category["moduleCount"] = len(category["modules"])
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        message = str(raised.exception)
        self.assertIn("category 'Hiders' modules", message)
        self.assertIn("category 'Misc' modules", message)

    def test_rejects_a_hidden_module_shown_in_menus(self) -> None:
        bad = state()
        theme = next(category for category in bad["modules"]["categories"] if category["name"] == "Theme")
        next(module for module in theme["modules"] if module["name"] == "UI Theme")["visibleInGui"] = True
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("category 'Theme' modules (name, visibleInGui)", str(raised.exception))

    def test_rejects_wrong_active_categories(self) -> None:
        bad = state()
        bad["modules"]["activeCategories"] = bad["modules"]["activeCategories"][:-1]
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("activeCategories expected", str(raised.exception))

    def test_rejects_wrong_category_count(self) -> None:
        bad = state()
        bad["modules"]["categoryCount"] = 7
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("categoryCount expected 10, got 7", str(raised.exception))

    def test_rejects_non_empty_qol_surface(self) -> None:
        bad = state()
        bad["qol"] = {"Mob ESP": {}}
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("qol expected empty object", str(raised.exception))

    def test_rejects_disabled_local_control_runtime_proof(self) -> None:
        bad = state()
        bad["misc"]["localControl"]["running"] = False
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("misc.localControl.running", str(raised.exception))

    def test_reports_the_local_control_flags_the_bridge_emits(self) -> None:
        proof = self.verifier.verify_runtime_state(health(), state(), 38765)
        self.assertEqual(
            {"enabled": True, "shouldRun": True, "running": True, "settingsEnabled": True, "settingsPort": 38765},
            proof["localControl"],
        )

    def test_rejects_a_bridge_that_reports_bridge_enabled_instead_of_should_run(self) -> None:
        bad = state()
        local_control = bad["misc"]["localControl"]
        local_control["bridgeEnabled"] = local_control.pop("shouldRun")
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        self.assertIn("misc.localControl.shouldRun expected true, got None", str(raised.exception))

    def test_rejects_a_repeated_category_even_when_the_counts_claim_the_catalog(self) -> None:
        bad = state()
        categories = bad["modules"]["categories"]
        categories.append(copy.deepcopy(next(category for category in categories if category["name"] == "Render")))
        self.assertEqual(11, len(categories))
        self.assertEqual(86, sum(len(category["modules"]) for category in categories))
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        message = str(raised.exception)
        self.assertIn("categories repeat ['Render']", message)
        self.assertIn("modules repeat ['X-Ray',", message)
        self.assertIn("categories expected", message)

    def test_rejects_a_module_listed_in_two_categories(self) -> None:
        bad = state()
        categories = {category["name"]: category for category in bad["modules"]["categories"]}
        categories["Misc"]["modules"].append(copy.deepcopy(categories["Render"]["modules"][0]))
        categories["Misc"]["moduleCount"] = len(categories["Misc"]["modules"])
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765)
        message = str(raised.exception)
        self.assertIn("modules repeat ['X-Ray']", message)
        self.assertIn("category 'Misc' modules", message)

    def test_rejects_non_title_screen_when_title_screen_is_required(self) -> None:
        bad = state()
        bad["screen"] = "net.minecraft.client.gui.screens.GenericMessageScreen"
        with self.assertRaises(SystemExit) as raised:
            self.verifier.verify_runtime_state(health(), bad, 38765, require_title_screen=True)
        self.assertIn("screen expected title screen", str(raised.exception))


def health():
    return {"ok": True, "port": 38765}


def runtime_categories(catalog):
    """Shapes the catalog the way ModuleManager.state() reports it."""
    return [
        {
            "name": category["name"],
            "moduleCount": len(category["modules"]),
            "modules": [
                {"name": module["name"], "enabled": False, "visibleInGui": module["visibleInGui"], "settingCount": 1}
                for module in category["modules"]
            ],
        }
        for category in catalog
    ]


def base_state():
    return {
        "ok": True,
        "screen": "net.minecraft.client.gui.screens.TitleScreen",
        "screenTitle": "Title Screen",
        "server": {"connected": False},
        "qol": {},
        "eventBus": {"subscriberCount": 21},
        "misc": {
            "localControl": {
                "enabled": True,
                "shouldRun": True,
                "running": True,
                "settingsEnabled": True,
                "settingsPort": 38765,
            }
        },
    }


def state():
    catalog = VERIFIER.load_catalog()
    runtime = base_state()
    runtime["scaffold"] = {
        "modId": "floydaddons",
        "modName": "Floyd Addons",
        "version": VERIFIER.mod_version(),
        "minecraftVersion": "26.1.2",
        "entrypoint": "gg.floyd.FloydAddonsMod",
        "mixinConfig": "floydaddons.mixins.json",
        "resourceNamespace": "floydaddons",
        "activeScaffold": "Floyd Fabric module/config/event/ClickGUI",
        "vendoredBehaviorSource": "vendor/floydaddons-fabric",
    }
    runtime["modules"] = {
        "moduleCount": sum(len(category["modules"]) for category in catalog),
        "categoryCount": len(catalog),
        "activeCategories": [
            category["name"] for category in catalog if any(module["visibleInGui"] for module in category["modules"])
        ],
        "categories": runtime_categories(catalog),
    }
    return runtime


def odin_state():
    """The 16-module Odin scaffold the verifier used to expect."""
    runtime = base_state()
    runtime["scaffold"] = {
        "modId": "floydaddons",
        "modName": "Floyd Addons",
        "version": "0.1.0",
        "minecraftVersion": "1.21.11",
        "entrypoint": "com.odtheking.odin.FloydAddonsMod",
        "mixinConfig": "floydaddons.mixins.json",
        "resourceNamespace": "floydaddons",
        "activeScaffold": "Odin Fabric module/config/event/ClickGUI",
        "vendoredBehaviorSource": "vendor/floydaddons-fabric",
    }
    runtime["modules"] = {
        "moduleCount": 16,
        "categories": [
            odin_category("Render", "Click GUI", "Render", "X-Ray", "Animations", "HUD", "Mob ESP"),
            odin_category("Hiders", "Hiders"),
            odin_category("Player", "Neck Hider", "Player Size"),
            odin_category("Camera", "Camera"),
            odin_category("Cosmetic", "Custom Skin", "Custom Cape", "Cone Hat"),
            odin_category("QOL"),
            odin_category("Misc", "Discord Presence", "Local Control", "Floyd Compatibility"),
        ],
    }
    return runtime


def odin_category(name: str, *modules: str):
    return {"name": name, "modules": [{"name": module} for module in modules]}

RUNTIME_CATEGORY_ASSERTIONS = {
    "verify-gemstone-tracker-runtime.py": "HUD",
    "verify-item-search-runtime.py": "QoL",
    "verify-slayer-boss-visibility-runtime.py": "Hiders",
}


class RuntimeVerifierCategoryTest(unittest.TestCase):
    """The live verifiers hard-code a category; it must match the runtime contract and their PASS label."""

    @staticmethod
    def category_assertions(source: str) -> list[ast.expr]:
        return [
            node.test
            for node in ast.walk(ast.parse(source))
            if isinstance(node, ast.Assert) and "['categories']" in ast.unparse(node.test)
        ]

    def test_registration_predicates_hold_against_the_contract(self) -> None:
        contract = json.loads(Path(__file__).with_name("runtime-scaffold-contract.json").read_text(encoding="utf-8"))
        initial = {"modules": {"categories": contract["categories"]}}
        for name, category in RUNTIME_CATEGORY_ASSERTIONS.items():
            with self.subTest(verifier=name):
                source = Path(__file__).with_name(name).read_text(encoding="utf-8")
                predicates = self.category_assertions(source)
                self.assertEqual(1, len(predicates))
                self.assertIn(category, ast.unparse(predicates[0]))
                self.assertIs(True, eval(compile(ast.Expression(predicates[0]), name, "eval"), {"initial": initial}))

    def test_pass_labels_name_the_registered_category(self) -> None:
        for name, category in RUNTIME_CATEGORY_ASSERTIONS.items():
            with self.subTest(verifier=name):
                source = Path(__file__).with_name(name).read_text(encoding="utf-8")
                labels = re.findall(r"PASS: (\w+)(?: registration| module)", source)
                self.assertEqual([category], labels)


if __name__ == "__main__":
    unittest.main()
