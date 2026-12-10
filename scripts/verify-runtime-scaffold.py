#!/usr/bin/env python3
"""Verify a running FloydAddons client exposes the Floyd scaffold and its module catalog."""

from __future__ import annotations

import argparse
import importlib.util
import json
import os
import sys
from collections import Counter
from pathlib import Path
from typing import Any


SCRIPTS_DIR = Path(__file__).resolve().parent
# What /state reports for this checkout: the categories in menu order, each with its modules in
# registration order, and the local control readiness flags. Kotlin tests pin this file to the
# compiled ModuleCatalog and FloydLocalControl.state(), so it always describes what this checkout builds.
CONTRACT_PATH = SCRIPTS_DIR / "runtime-scaffold-contract.json"
GRADLE_PROPERTIES = SCRIPTS_DIR.parent / "gradle.properties"
# The Stonecutter versions in settings.gradle.kts.
SUPPORTED_MINECRAFT_VERSIONS = ("26.1.2", "26.2", "26.3")


def load_contract(path: Path = CONTRACT_PATH) -> dict[str, Any]:
    return json.loads(path.read_text(encoding="utf-8"))


def load_catalog(path: Path = CONTRACT_PATH) -> list[dict[str, Any]]:
    return load_contract(path)["categories"]


def local_control_ready_flags(path: Path = CONTRACT_PATH) -> list[str]:
    return load_contract(path)["localControlReadyFlags"]


def mod_version(path: Path = GRADLE_PROPERTIES) -> str:
    for line in path.read_text(encoding="utf-8").splitlines():
        key, separator, value = line.partition("=")
        if separator and key.strip() == "mod_version":
            return value.strip()
    raise RuntimeError(f"mod_version is missing from {path}")


def expected_scaffold() -> dict[str, str]:
    return {
        "modId": "floydaddons",
        "modName": "Floyd Addons",
        "version": mod_version(),
        "entrypoint": "gg.floyd.FloydAddonsMod",
        "mixinConfig": "floydaddons.mixins.json",
        "resourceNamespace": "floydaddons",
        "activeScaffold": "Floyd Fabric module/config/event/ClickGUI",
        "vendoredBehaviorSource": "vendor/floydaddons-fabric",
    }


def load_bridge_helpers() -> Any:
    path = Path(__file__).with_name("verify-live-hypixel-acquisition.py")
    spec = importlib.util.spec_from_file_location("live_hypixel_verifier", path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"Could not load {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Verify a running FloydAddons client exposes the Floyd scaffold and its module catalog."
    )
    parser.add_argument(
        "--config",
        default=os.environ.get("FLOYD_CONTROL_CONFIG", "run/config/floydaddons/control-bridge.json"),
        help="Path to control-bridge.json. Default: run/config/floydaddons/control-bridge.json",
    )
    parser.add_argument("--host", default=os.environ.get("FLOYD_CONTROL_HOST", "127.0.0.1"))
    parser.add_argument("--port", type=int, default=None)
    parser.add_argument("--token", default=os.environ.get("FLOYD_CONTROL_TOKEN"))
    parser.add_argument("--timeout", type=float, default=5.0)
    parser.add_argument(
        "--require-title-screen",
        action="store_true",
        help="Require /state to report Minecraft's title screen.",
    )
    parser.add_argument("--json", action="store_true", help="Print machine-readable proof JSON on success.")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    bridge = load_bridge_helpers()
    bridge.validate_loopback_host(args.host)
    bridge.validate_timeout(args.timeout)
    port, token = bridge.load_bridge(args)

    health = bridge.request_json(args.host, port, token, "GET", "/health", args.timeout)
    state = bridge.request_json(args.host, port, token, "GET", "/state", args.timeout)
    proof = verify_runtime_state(health, state, port, require_title_screen=args.require_title_screen)
    if args.json:
        print(json.dumps(proof, indent=2, sort_keys=True))
    else:
        print("runtime Floyd scaffold verified")
    return 0


def verify_runtime_state(
    health: dict[str, Any],
    state: dict[str, Any],
    expected_port: int,
    require_title_screen: bool = False,
) -> dict[str, Any]:
    failures: list[str] = []

    if health.get("ok") is not True:
        failures.append("/health ok is not true")
    if health.get("port") != expected_port:
        failures.append(f"/health port expected {expected_port}, got {health.get('port')!r}")

    if state.get("ok") is not True:
        failures.append("/state ok is not true")
    if require_title_screen and state.get("screen") != "net.minecraft.client.gui.screens.TitleScreen":
        failures.append(f"screen expected title screen, got {state.get('screen')!r}")

    scaffold = state.get("scaffold")
    if not isinstance(scaffold, dict):
        failures.append("/state scaffold is missing")
        scaffold = {}
    scaffold_expectations = expected_scaffold()
    for key, expected in scaffold_expectations.items():
        if scaffold.get(key) != expected:
            failures.append(f"scaffold.{key} expected {expected!r}, got {scaffold.get(key)!r}")
    if scaffold.get("minecraftVersion") not in SUPPORTED_MINECRAFT_VERSIONS:
        failures.append(
            f"scaffold.minecraftVersion expected one of {list(SUPPORTED_MINECRAFT_VERSIONS)!r}, "
            f"got {scaffold.get('minecraftVersion')!r}"
        )

    catalog = load_catalog()
    expected_categories = [
        (category["name"], [(module["name"], module["visibleInGui"]) for module in category["modules"]])
        for category in catalog
    ]
    expected_names = [name for name, _ in expected_categories]
    expected_module_count = sum(len(entries) for _, entries in expected_categories)
    expected_active = [name for name, entries in expected_categories if any(visible for _, visible in entries)]

    modules = state.get("modules")
    if not isinstance(modules, dict):
        failures.append("/state modules is missing")
        modules = {}
    if modules.get("moduleCount") != expected_module_count:
        failures.append(f"moduleCount expected {expected_module_count}, got {modules.get('moduleCount')!r}")
    if modules.get("categoryCount") != len(expected_categories):
        failures.append(f"categoryCount expected {len(expected_categories)}, got {modules.get('categoryCount')!r}")
    if modules.get("activeCategories") != expected_active:
        failures.append(f"activeCategories expected {expected_active!r}, got {modules.get('activeCategories')!r}")
    categories = modules.get("categories")
    if not isinstance(categories, list):
        failures.append("modules.categories is missing")
        categories = []

    # Every reported entry counts, in order: a repeated category or module is a failure, never merged away.
    actual_categories: list[tuple[Any, list[tuple[Any, Any]]]] = []
    for index, category in enumerate(categories):
        if not isinstance(category, dict):
            failures.append(f"modules.categories[{index}] is not an object, got {category!r}")
            continue
        name = category.get("name")
        module_entries = category.get("modules")
        if not isinstance(module_entries, list):
            failures.append(f"category {name!r} modules is missing")
            module_entries = []
        if category.get("moduleCount") != len(module_entries):
            failures.append(f"category {name!r} moduleCount expected {len(module_entries)}, got {category.get('moduleCount')!r}")
        actual_categories.append((
            name,
            [(module.get("name"), module.get("visibleInGui")) if isinstance(module, dict) else (module, None) for module in module_entries],
        ))
    actual_names = [name for name, _ in actual_categories]
    repeated_categories = repeated(actual_names)
    if repeated_categories:
        failures.append(f"categories repeat {repeated_categories!r}")
    repeated_modules = repeated([module for _, entries in actual_categories for module, _ in entries])
    if repeated_modules:
        failures.append(f"modules repeat {repeated_modules!r}")
    if actual_names != expected_names:
        failures.append(f"categories expected {expected_names!r}, got {actual_names!r}")
    for (name, expected_entries), (actual_name, actual_entries) in zip(expected_categories, actual_categories):
        if actual_name == name and actual_entries != expected_entries:
            failures.append(
                f"category {name!r} modules (name, visibleInGui) expected {expected_entries!r}, got {actual_entries!r}"
            )

    qol = state.get("qol")
    if qol != {}:
        failures.append(f"qol expected empty object, got {qol!r}")

    event_bus = state.get("eventBus")
    if not isinstance(event_bus, dict) or not isinstance(event_bus.get("subscriberCount"), int):
        failures.append("eventBus.subscriberCount is missing")

    local_control = nested(state, "misc", "localControl")
    if not isinstance(local_control, dict):
        failures.append("misc.localControl proof is missing")
        local_control = {}
    ready_flags = local_control_ready_flags()
    for key in ready_flags:
        if local_control.get(key) is not True:
            failures.append(f"misc.localControl.{key} expected true, got {local_control.get(key)!r}")
    if local_control.get("settingsPort") != expected_port:
        failures.append(f"misc.localControl.settingsPort expected {expected_port}, got {local_control.get('settingsPort')!r}")

    if failures:
        raise SystemExit("\n".join(failures))

    return {
        "health": {"ok": health.get("ok"), "port": health.get("port")},
        "screen": state.get("screen"),
        "screenTitle": state.get("screenTitle"),
        "serverConnected": nested(state, "server", "connected"),
        "moduleCount": modules.get("moduleCount"),
        "categoryCount": modules.get("categoryCount"),
        "activeCategories": modules.get("activeCategories"),
        "categories": {name: [module for module, _ in entries] for name, entries in actual_categories},
        "qol": qol,
        "eventBusSubscriberCount": event_bus.get("subscriberCount") if isinstance(event_bus, dict) else None,
        "localControl": {key: local_control.get(key) for key in (*ready_flags, "settingsPort")},
        "scaffold": {key: scaffold.get(key) for key in (*scaffold_expectations, "minecraftVersion")},
    }


def repeated(names: list[Any]) -> list[str]:
    """The names listed more than once, in first-seen order."""
    counts = Counter(name for name in names if isinstance(name, str))
    return [name for name, count in counts.items() if count > 1]


def nested(data: dict[str, Any], *keys: str) -> Any:
    current: Any = data
    for key in keys:
        if not isinstance(current, dict):
            return None
        current = current.get(key)
    return current


if __name__ == "__main__":
    sys.exit(main())
