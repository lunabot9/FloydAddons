"""Regression: two incompatible Compose versions must coexist on the JVM.

Set FLOYD_UI_ISOLATION_JARS to built Floyd JARs (separated by os.pathsep) to also isolate them and
run PolyCompose's own classpath check and the asset checks against the shipped UI stack.
"""
import importlib.util
import io
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import unittest
import zipfile

spec = importlib.util.spec_from_file_location("isolation", Path(__file__).with_name("isolate-ui-libraries.py"))
isolation = importlib.util.module_from_spec(spec)
spec.loader.exec_module(isolation)


def jar(entries):
    out = io.BytesIO()
    with zipfile.ZipFile(out, "w") as archive:
        for name, value in entries.items():
            archive.writestr(name, value)
    return out.getvalue()


BUILT_JARS = [Path(p) for p in os.environ.get("FLOYD_UI_ISOLATION_JARS", "").split(os.pathsep) if p]
CLASSPATH_CHECK = "org.polyfrost.compose.minecraft.platform.ComposeClasspathCheck"
# Another mod's stock Compose Multiplatform: Skia/Skiko, and Compose UI without PolyCompose's Skia replacement.
STOCK_SKIA = ("org.jetbrains.skia.Canvas", "org.jetbrains.skiko.Library")
STOCK_COMPOSE = ("androidx.compose.ui.platform.ComposeUiSkikoRuntime_nonAndroidKt", "androidx.compose.ui.node.RootNodeOwner")
# PolyCompose 3.1.5's ComposeClasspathCheck, with the same probe strings and lookups.
POLYCOMPOSE_CHECK = {
    "org/polyfrost/compose/minecraft/platform/ComposeClasspathCheck.java": """
        package org.polyfrost.compose.minecraft.platform;
        public final class ComposeClasspathCheck {
            public static final ComposeClasspathCheck INSTANCE = new ComposeClasspathCheck();
            private static final String[] STOCK = {"org/jetbrains/skia/Canvas.class", "org/jetbrains/skiko/Library.class",
                "androidx/compose/ui/platform/ComposeUiSkikoRuntime_nonAndroidKt.class"};
            private static final String REMAPPED = "org/polyfrost/compose/skiko/SkiaGraphicsContext";
            public void verify() throws Exception {
                ClassLoader loader = ComposeClasspathCheck.class.getClassLoader();
                for (String name : STOCK) if (loader.getResource(name) != null) throw new IllegalStateException("Stock Skia: " + name);
                for (java.net.URL owner : java.util.Collections.list(loader.getResources("androidx/compose/ui/node/RootNodeOwner.class"))) {
                    try (java.io.InputStream in = owner.openStream()) {
                        if (!new String(in.readAllBytes(), "ISO-8859-1").contains(REMAPPED)) throw new IllegalStateException("Stock Compose: " + owner);
                    }
                }
            }
        }""",
    "org/polyfrost/compose/skiko/SkiaGraphicsContext.java": "package org.polyfrost.compose.skiko; public class SkiaGraphicsContext {}",
    "androidx/compose/ui/node/RootNodeOwner.java":
        "package androidx.compose.ui.node; public class RootNodeOwner { org.polyfrost.compose.skiko.SkiaGraphicsContext context; }",
}
HARNESS = """public class Main { public static void main(String[] args) throws Throwable {
    Object check = Class.forName(args[0]).getField("INSTANCE").get(null);
    try { check.getClass().getMethod("verify").invoke(check); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
    System.out.print("verified");
} }"""
ASSET_PATH = re.compile(rb"(?<![\w.-])assets/[a-z0-9_.-]+/[\w./-]*\.\w+(?![\w./\x01-])")


def compile_sources(directory, sources, classpath=None):
    directory.mkdir()
    paths = []
    for name, content in sources.items():
        p = directory / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(content)
        paths.append(str(p))
    command = ["javac", "-d", str(directory)]
    if classpath:
        command += ["-cp", str(classpath)]
    subprocess.run(command + paths, check=True, capture_output=True)
    return directory


def classes(directory):
    return {p.relative_to(directory).as_posix(): p.read_bytes() for p in directory.rglob("*.class")}


def stubs(directory, names):
    return compile_sources(directory, {n.replace(".", "/") + ".java": "package %s; public class %s {}" % tuple(n.rsplit(".", 1))
                                       for n in names})


def nested(data, prefix):
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        return archive.read(next(name for name in archive.namelist() if name.startswith(prefix)))


def constants(data):
    """Constant pool: index -> UTF8 bytes, or (tag, payload) for other entries."""
    sizes = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}
    pool, pos, index = {}, 10, 1
    while index < struct.unpack_from(">H", data, 8)[0]:
        tag = data[pos]
        size = 2 + struct.unpack_from(">H", data, pos + 1)[0] if tag == 1 else sizes[tag]
        pool[index] = data[pos + 3:pos + 1 + size] if tag == 1 else (tag, data[pos + 1:pos + 1 + size])
        pos += 1 + size
        index += 2 if tag in (5, 6) else 1
    return pool


def identifiers(data, pool):
    """Literal Identifier.fromNamespaceAndPath(namespace, path) calls: ldc, ldc, invokestatic."""
    def u2(raw, offset=0):
        return struct.unpack_from(">H", raw, offset)[0]

    def string(narrow, wide):
        entry = pool.get(narrow[0] if narrow else u2(wide))
        return pool[u2(entry[1])].decode() if isinstance(entry, tuple) and entry[0] == 8 else None

    found = set()
    for match in re.finditer(rb"(?=(?:\x12(.)|\x13(..))(?:\x12(.)|\x13(..))\xb8(..))", data, re.S):
        method = pool.get(u2(match[5]))
        if not isinstance(method, tuple) or method[0] != 10:
            continue
        owner, member = pool[u2(pool[u2(method[1])][1])], pool[u2(pool[u2(method[1], 2)][1])]
        namespace, path = string(match[1], match[2]), string(match[3], match[4])
        if (owner, member) == (b"net/minecraft/resources/Identifier", b"fromNamespaceAndPath") and namespace and path:
            found.add(f"{namespace}:{path}")
    return found


def index(data):
    """Entries, literal identifiers, UTF8 constants and text assets of a JAR and its nested JARs."""
    entries, ids, strings, texts = set(), set(), [], {}

    def walk(content):
        with zipfile.ZipFile(io.BytesIO(content)) as archive:
            for name in archive.namelist():
                entries.add(name)
                if name.endswith(".jar"):
                    walk(archive.read(name))
                elif name.endswith(".class"):
                    raw = archive.read(name)
                    pool = constants(raw)
                    ids.update(identifiers(raw, pool))
                    strings.extend(value for value in pool.values() if isinstance(value, bytes))
                elif re.fullmatch(r"assets/[^/]+/.+\.(?:json|txt|fsh|vsh|glsl)", name):
                    texts[name] = archive.read(name)
    walk(data)
    return entries, ids, strings, texts


def resources(original, isolated):
    """Resolve the isolated UI stack's resource references; return (checked assets, problems)."""
    before, _, _, original_texts = index(original)
    entries, ids, strings, texts = index(isolated)
    checked, problems = [], []

    def need(name, source):
        checked.append(name)
        if name not in entries:
            problems.append(f"{source}: missing {name}")

    def keys(assets):
        return {key for name, content in assets.items() if "/lang/" in name and name.endswith(".json") for key in json.loads(content)}

    original_keys, isolated_keys = keys(original_texts), keys(texts)
    shipped = {}
    for name in before:
        if re.fullmatch(r"assets/[^/]+/.+\.\w+", name):
            shipped.setdefault(name.split("/")[1], []).append(name.split("/", 2)[2])
    for identifier in sorted(ids):
        namespace, path = identifier.split(":", 1)
        source = namespace.removeprefix("floyd_ui_")
        # Whatever the original JAR resolved for an identifier (post chain, shader, sprite,
        # category translation) must resolve in the namespace the isolated bytecode uses.
        for asset in shipped.get(source, ()):
            stem = asset.rsplit(".", 1)[0]
            if stem == path or stem.endswith("/" + path):
                need(f"assets/{namespace}/{asset}", identifier)
        if f"key.category.{source}.{path}" in original_keys and f"key.category.{namespace}.{path}" not in isolated_keys:
            problems.append(f"{identifier}: untranslated key.category.{namespace}.{path}")
    ui_texts = {n: c for n, c in texts.items() if n.split("/")[1].startswith("floyd_ui_") or isolation.owned_id(n.split("/")[1])}
    for name, content in [("bytecode", b"\n".join(strings)), *sorted(ui_texts.items())]:
        for match in ASSET_PATH.finditer(content):
            need(match[0].decode(), name)
    for name, content in sorted(ui_texts.items()):
        if "/post_effect/" in name:
            chain = json.loads(content)
            for step in chain["passes"]:
                for key, extension in (("vertex_shader", "vsh"), ("fragment_shader", "fsh")):
                    namespace, path = step[key].split(":", 1)
                    if namespace != "minecraft":
                        need(f"assets/{namespace}/shaders/{path}.{extension}", name)
                # Targets the chain does not declare are supplied by code under the same identifier.
                for target in [i["target"] for i in step.get("inputs", []) if "target" in i] + [step["output"]]:
                    if target not in chain.get("targets", {}) and not target.startswith("minecraft:") and target not in ids:
                        problems.append(f"{name}: no code supplies target {target}")
        for match in re.finditer(rb"#(?:moj_import|include) <([a-z0-9_.-]+):([\w./-]+)>", content):
            if match[1] != b"minecraft":
                need(f"assets/{match[1].decode()}/shaders/include/{match[2].decode()}", name)
        if name.endswith("/sounds.json"):
            for event in json.loads(content).values():
                for sound in event["sounds"]:
                    namespace, path = (sound if isinstance(sound, str) else sound["name"]).split(":", 1)
                    # OneConfig downloads its larger sounds at runtime instead of shipping them.
                    manifest = json.loads(texts.get(f"assets/{namespace}/sounds/external_sounds.json", b'{"files": {}}'))
                    if f"{path}.ogg" not in manifest["files"]:
                        need(f"assets/{namespace}/sounds/{path}.ogg", name)
    return checked, problems


class IsolationTest(unittest.TestCase):
    maxDiff = None

    def test_nested_metadata_services_resources_and_native_bytes(self):
        native = bytes(range(256))
        shared = jar({"fabric.mod.json": '{"id":"org_jetbrains_skiko_skiko-awt"}',
                      "META-INF/skiko.kotlin_module": b"unchanged index", "skiko.dll": native})
        shim = jar({"org/polyfrost/oneconfig/compat/marker.properties": "type=androidx.compose.Service"})
        nested = jar({
            "fabric.mod.json": json.dumps({"id": "oneconfigv1", "entrypoints": {"client": ["org.polyfrost.oneconfig.Boot"]},
                "mixins": ["mixins.oneconfigv1.json"], "depends": {"compose-multiplatform": "*"}}),
            "mixins.oneconfigv1.json": '{"package":"org.polyfrost.oneconfig.mixin"}',
            "META-INF/services/androidx.compose.Service": "org.polyfrost.oneconfig.Provider",
            "META-INF/module.kotlin_module": b"compile-time index",
            "skiko.dll": native,
            "META-INF/jars/skiko.jar": shared,
            "META-INF/oneconfig/shim.jar": shim,
        })
        transformed = isolation.rewrite_archive(jar({"META-INF/jars/ui.jar": nested}))
        with zipfile.ZipFile(io.BytesIO(transformed)) as outer:
            with zipfile.ZipFile(io.BytesIO(outer.read("META-INF/jars/ui.jar"))) as inner:
                m = json.loads(inner.read("fabric.mod.json"))
                self.assertEqual(m["id"], "floyd_ui_oneconfigv1")
                self.assertIn("floyd_ui_compose-multiplatform", m["depends"])
                self.assertIn(m["mixins"][0], inner.namelist())
                self.assertEqual(inner.read("skiko.dll"), native)
                self.assertEqual(inner.read("META-INF/jars/skiko.jar"), shared)
                with zipfile.ZipFile(io.BytesIO(inner.read("META-INF/oneconfig/shim.jar"))) as shim_archive:
                    self.assertEqual(shim_archive.read("gg/floyd/internal/uilibs/org/polyfrost/oneconfig/compat/marker.properties"),
                                     b"type=gg.floyd.internal.uilibs.androidx.compose.Service")
                self.assertNotIn("META-INF/module.kotlin_module", inner.namelist())
                self.assertEqual(inner.read("META-INF/services/gg.floyd.internal.uilibs.androidx.compose.Service"),
                    b"gg.floyd.internal.uilibs.org.polyfrost.oneconfig.Provider")
        self.assertEqual(isolation.rewrite_archive(transformed), transformed)

    def test_incompatible_versions_execute_together(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            new, old, caller = root / "new", root / "old", root / "caller"
            compile_sources(new, {
                "androidx/compose/Runtime.java": 'package androidx.compose; public class Runtime { public static String newApi() { return "private"; } }',
                "org/polyfrost/oneconfig/Ui.java": 'package org.polyfrost.oneconfig; public class Ui { public static String render() { return androidx.compose.Runtime.newApi(); } }',
                "Floyd.java": 'public class Floyd { public static String render() { return org.polyfrost.oneconfig.Ui.render(); } }',
            })
            compile_sources(old, {"androidx/compose/Runtime.java": 'package androidx.compose; public class Runtime { public static String oldApi() { return "nebula"; } }'})
            isolated = root / "private.jar"
            original = root / "original.jar"
            original.write_bytes(jar({p.relative_to(new).as_posix(): p.read_bytes() for p in new.rglob("*.class")}))
            isolated.write_bytes(isolation.rewrite_archive(original.read_bytes()))
            self.assertGreater(isolation.verify_archive(isolated.read_bytes()), 0)
            compile_sources(caller, {"Main.java": 'public class Main { public static void main(String[] args) { System.out.print(androidx.compose.Runtime.oldApi()+":"+Floyd.render()); } }'}, os.pathsep.join(map(str, [old, isolated])))
            broken = subprocess.run(["java", "-cp", os.pathsep.join(map(str, [old, original, caller])), "Main"], capture_output=True, text=True)
            self.assertNotEqual(broken.returncode, 0)
            self.assertIn("NoSuchMethodError", broken.stderr)
            result = subprocess.run(["java", "-cp", os.pathsep.join(map(str, [old, isolated, caller])), "Main"], check=True, capture_output=True, text=True)
            self.assertEqual(result.stdout, "nebula:private")

    def test_classpath_check_ignores_public_stock_compose(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            polycompose = jar({"fabric.mod.json": '{"id":"polycompose"}', **classes(compile_sources(root / "source", POLYCOMPOSE_CHECK))})
            runtime = root / "polycompose.jar"
            runtime.write_bytes(nested(isolation.rewrite_archive(jar({"META-INF/jars/polycompose.jar": polycompose})), "META-INF/jars/"))
            self.assert_classpath_check(root, [runtime])

    def test_private_assets_and_resource_locations_resolve(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            minecraft = compile_sources(root / "minecraft", {"net/minecraft/resources/Identifier.java": "package net.minecraft.resources; "
                "public class Identifier { public static Identifier fromNamespaceAndPath(String n, String p) { return null; } }"})
            code = classes(compile_sources(root / "code", {
                "org/polyfrost/compose/minecraft/render/blaze/UiBlur.java": """
                    package org.polyfrost.compose.minecraft.render.blaze;
                    import net.minecraft.resources.Identifier;
                    public class UiBlur {
                        static final String EFFECT = "/assets/polycompose/shaders/include/poly_effect.glsl";
                        static final Identifier CHAIN = Identifier.fromNamespaceAndPath("polycompose", "ui_blur");
                        static final Identifier OUT = Identifier.fromNamespaceAndPath("polycompose", "ui_blur_out");
                        static final Identifier CATEGORY = Identifier.fromNamespaceAndPath("polycompose", "main");
                    }""",
                "org/polyfrost/oneconfig/internal/PauseMenuButton.java": """
                    package org.polyfrost.oneconfig.internal;
                    import net.minecraft.resources.Identifier;
                    public class PauseMenuButton {
                        static final String ICON = "/assets/oneconfig/ico/close.svg";
                        static final Identifier SPRITE = Identifier.fromNamespaceAndPath("oneconfig", "pause_menu");
                    }""",
            }, minecraft))
            chain = {"targets": {"polycompose:ui_blur_a": {}}, "passes": [
                {"vertex_shader": "minecraft:core/screenquad", "fragment_shader": "polycompose:post/ui_blur_down",
                 "inputs": [{"sampler_name": "In", "target": "minecraft:main"}], "output": "polycompose:ui_blur_a"},
                {"vertex_shader": "minecraft:core/screenquad", "fragment_shader": "polycompose:post/ui_blur",
                 "inputs": [{"sampler_name": "In", "target": "polycompose:ui_blur_a"}], "output": "polycompose:ui_blur_out"}]}
            polycompose = jar({
                "fabric.mod.json": '{"id":"polycompose"}',
                **{name: data for name, data in code.items() if "/compose/" in name},
                "assets/polycompose/post_effect/ui_blur.json": json.dumps(chain),
                "assets/polycompose/shaders/post/ui_blur.fsh": "#moj_import <polycompose:poly_effect.glsl>\n#moj_import <minecraft:globals.glsl>\n",
                "assets/polycompose/shaders/post/ui_blur_down.fsh": "void main() {}\n",
                "assets/polycompose/shaders/include/poly_effect.glsl": "vec4 effect(vec4 color) { return color; }\n",
                "assets/polycompose/lang/en_us.json": json.dumps({"key.category.polycompose.main": "PolyCompose", "polycompose.profiler.on": "On"}),
            })
            oneconfig = jar({
                "fabric.mod.json": '{"id":"oneconfig"}',
                **{name: data for name, data in code.items() if "/oneconfig/" in name},
                "assets/oneconfig/ico/close.svg": "<svg/>",
                "assets/oneconfig/textures/gui/sprites/pause_menu.png": b"png",
                "assets/oneconfig/sounds.json": json.dumps({"ui.click": {"sounds": ["oneconfig:ui/click"]},
                                                            "ui.pad_loop": {"sounds": [{"name": "oneconfig:ui/pad_loop", "stream": True}]}}),
                "assets/oneconfig/sounds/ui/click.ogg": b"ogg",
                "assets/oneconfig/sounds/external_sounds.json": json.dumps({"files": {"ui/pad_loop.ogg": {}}}),
            })
            original = jar({"META-INF/jars/polycompose.jar": polycompose, "META-INF/jars/oneconfig.jar": oneconfig})
            isolated = isolation.rewrite_archive(original)
            isolation.verify_archive(isolated)
            checked, problems = resources(original, isolated)
            self.assertEqual(problems, [])
            self.assertIn("assets/floyd_ui_polycompose/post_effect/ui_blur.json", checked)
            self.assertIn("assets/floyd_ui_polycompose/shaders/include/poly_effect.glsl", checked)
            self.assertIn("assets/floyd_ui_oneconfig/sounds/ui/click.ogg", checked)

    @unittest.skipUnless(BUILT_JARS, "set FLOYD_UI_ISOLATION_JARS to check built Floyd JARs")
    def test_built_jars(self):
        gradle = {Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")), Path.home() / ".gradle"}

        def cached(group, name):
            jars = sorted(p for home in gradle for p in home.glob(f"caches/modules-2/files-2.1/{group}/{name}/*/*/{name}-*.jar")
                          if not p.stem.endswith("-sources"))
            self.assertTrue(jars, f"PolyCompose's classpath check needs {name} from the Gradle cache")
            return jars[-1]

        # The real check runs on Kotlin and names the offending mod through Fabric Loader's API.
        libraries = [cached("org.jetbrains.kotlin", "kotlin-stdlib"), cached("net.fabricmc", "fabric-loader")]
        for path in BUILT_JARS:
            original = path.read_bytes()
            isolated = isolation.rewrite_archive(original)
            with self.subTest(jar=path.name, check="resources"):
                isolation.verify_archive(isolated)
                checked, problems = resources(original, isolated)
                self.assertEqual(problems, [])
                self.assertIn("assets/floyd_ui_polycompose/post_effect/ui_blur.json", checked)
            with self.subTest(jar=path.name, check="classpath"), tempfile.TemporaryDirectory() as temp:
                root = Path(temp)
                polycompose = nested(isolated, "META-INF/jars/polycompose-")
                runtime = [root / "polycompose.jar", root / "ui-desktop.jar", *libraries]
                runtime[0].write_bytes(polycompose)
                runtime[1].write_bytes(nested(polycompose, "META-INF/jars/ui-desktop-"))
                self.assert_classpath_check(root, runtime)

    def assert_classpath_check(self, root, runtime):
        """The isolated check ignores another mod's public stock runtime and still rejects a private one."""
        harness = compile_sources(root / "harness", {"Main.java": HARNESS})
        public = stubs(root / "public", STOCK_SKIA + STOCK_COMPOSE)
        private_skia = stubs(root / "private-skia", [isolation.PREFIX + name for name in STOCK_SKIA])
        private_compose = stubs(root / "private-compose", [isolation.PREFIX + STOCK_COMPOSE[1]])

        def verify(*extra):
            classpath = os.pathsep.join(map(str, [harness, *runtime, *extra]))
            return subprocess.run(["java", "-cp", classpath, "Main", isolation.PREFIX + CLASSPATH_CHECK], capture_output=True, text=True)

        for extra in ([], [public]):
            result = verify(*extra)
            self.assertEqual(result.stdout, "verified", result.stderr)
        for broken in (private_skia, private_compose):
            result = verify(broken)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("IllegalStateException", result.stderr)


if __name__ == "__main__":
    unittest.main()
