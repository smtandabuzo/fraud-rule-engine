"""Compare actual native Playwright 1.56.1 HTML reports using synthetic markers only.

Inspect embedded ZIP/JSON, never log marker contents or upload a report.
An unsafe native report must FAIL the marker-based distribution gate.
"""
import base64
import io
import json
import os
from pathlib import Path
import re
import zipfile

ROOT = Path(os.environ["PROBE_ROOT"])
MARKERS = {
    "ACTION": os.environ["PROBE_ACTION"],
    "EXPLICIT_METADATA": os.environ["PROBE_METADATA"],
    "ENV_ONLY": os.environ["PROBE_ENV"],
}
FIELD_NAMES = {"metadata", "title", "params", "message", "stdout", "stderr", "snippet", "stack"}
MODES = ("fill", "evaluate", "isolated-evaluate", "isolated-fill", "isolated-metadata-control")

def inspect(folder):
    data = (folder / "index.html").read_bytes()
    payload, = re.findall(rb"data:application/zip;base64,([A-Za-z0-9+/=]+)", data)
    found = {name: set() for name in MARKERS}
    def walk(obj, field="OTHER"):
        if isinstance(obj, str):
            for name, marker in MARKERS.items():
                if marker in obj:
                    found[name].add(field)
        elif isinstance(obj, list):
            for item in obj:
                walk(item, field)
        elif isinstance(obj, dict):
            for key, value in obj.items():
                walk(key, "JSON_KEY")
                walk(value, key if key in FIELD_NAMES else field)
    with zipfile.ZipFile(io.BytesIO(base64.b64decode(payload, validate=True))) as archive:
        assert "report.json" in archive.namelist(), "Not a native report archive"
        for entry in archive.namelist():
            assert entry.endswith(".json"), "Unexpected binary attachment"
            walk(json.loads(archive.read(entry)))
    return found

results = {}
for mode in MODES:
    results[mode] = inspect(ROOT / mode)
    print(mode, json.dumps({key: sorted(fields) for key, fields in results[mode].items()}))

def distribution_gate(found):
    # Mirror the exact-marker principle of PR #145's fail-closed export gate.
    # Real export additionally enforces report shape, integrity, review and heuristics.
    if any(fields for fields in found.values()):
        raise ValueError("DENIED: marker present in native report")
    return True

for mode in ("fill", "evaluate", "isolated-fill", "isolated-metadata-control"):
    try:
        distribution_gate(results[mode])
    except ValueError:
        pass
    else:
        raise AssertionError("Unsafe native report incorrectly accepted: " + mode)

assert "metadata" in results["fill"]["ENV_ONLY"], "Environment-only exposure control missing"
assert "title" in results["fill"]["ACTION"], "Native fill action title exposure control missing"
assert "title" not in results["evaluate"]["ACTION"], "Alternative should not expose password in action title"
assert "metadata" in results["evaluate"]["ENV_ONLY"], "Alternative must not mask environment exposure"
assert "metadata" in results["isolated-metadata-control"]["EXPLICIT_METADATA"], "Explicit metadata control missing"
for mode in ("isolated-evaluate", "isolated-fill", "isolated-metadata-control"):
    assert not results[mode]["ENV_ONLY"], "Runner environment leaked into isolated report"
    assert "metadata" not in results[mode]["ACTION"], "Password marker leaked to metadata"
assert not results["isolated-evaluate"]["EXPLICIT_METADATA"], "Metadata control unexpectedly included"
assert not results["isolated-fill"]["EXPLICIT_METADATA"], "Metadata control unexpectedly included"
assert not results["isolated-evaluate"]["ACTION"], "Password marker remains in isolated alternative report"
assert not results["isolated-metadata-control"]["ACTION"], "Explicit metadata test includes password marker"
assert "title" in results["isolated-fill"]["ACTION"], "Isolated native fill is not safe to distribute"
assert distribution_gate(results["isolated-evaluate"])
print("PASS: unsafe cases denied and isolated alternative report has no synthetic markers")
