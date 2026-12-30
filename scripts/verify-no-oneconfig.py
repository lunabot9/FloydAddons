"""Check shipped archives, including every nested library, for OneConfig code/dependencies."""
import io
import json
from pathlib import Path
import sys
import zipfile

FORBIDDEN_IDS = {"oneconfig", "oneconfigv1", "oneconfigbootstrap"}


def verify(data, label):
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        if "fabric.mod.json" in jar.namelist():
            metadata = json.loads(jar.read("fabric.mod.json"))
            identities = {metadata["id"], *metadata.get("provides", [])}
            assert not identities & FORBIDDEN_IDS, f"OneConfig mod bundled: {label}"
            assert not set(metadata.get("depends", {})) & FORBIDDEN_IDS, f"OneConfig required: {label}"
        for name in jar.namelist():
            if name.endswith(".jar"):
                verify(jar.read(name), f"{label}!{name}")
            elif name.endswith(".class"):
                contents = jar.read(name)
                assert b"org/polyfrost/oneconfig/" not in contents, f"OneConfig reference: {label}!{name}"
                assert b"org.polyfrost.oneconfig." not in contents, f"Reflective OneConfig reference: {label}!{name}"


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("Usage: python scripts/verify-no-oneconfig.py <jar> [jar ...]")
    for argument in sys.argv[1:]:
        path = Path(argument)
        verify(path.read_bytes(), str(path))
        print(f"PASS: {path.name} has no OneConfig mod, dependency, or class references")
