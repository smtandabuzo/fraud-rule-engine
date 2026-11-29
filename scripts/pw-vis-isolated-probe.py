"""Inspect only synthetic diagnostic reports; never print values or raw reports."""
import base64
import io
import json
import os
import re
import zipfile
from pathlib import Path

markers = {"PROBE_ACTION": os.environ["PROBE_ACTION"], "PROBE_METADATA": "synthetic-metadata-canary-4b8c92", "PROBE_ENV": os.environ["PROBE_ENV"]}
fields = {"metadata", "title", "params", "message", "stdout", "stderr", "snippet", "stack"}
def inspect(folder):
    data = (folder / "index.html").read_bytes()
    payload, = re.findall(rb"data:application/zip;base64,([A-Za-z0-9+/=]+)", data)
    found = {k: set() for k in markers}
    def walk(obj, category="other"):
        if isinstance(obj, str):
            for k, marker in markers.items():
                if marker in obj:
                    found[k].add(category)
        elif isinstance(obj, list):
            for value in obj:
                walk(value, category)
        elif isinstance(obj, dict):
            for key, value in obj.items():
                walk(key, "key")
                walk(value, key if key in fields else category)
    with zipfile.ZipFile(io.BytesIO(base64.b64decode(payload, validate=True))) as archive:
        assert "report.json" in archive.namelist()
        for name in archive.namelist():
            assert name.endswith(".json")
            walk(json.loads(archive.read(name)))
    return found

results = {}
for mode in ("fill", "evaluate", "metadata-control"):
    results[mode] = inspect(Path(os.environ["PROBE_ROOT"]) / mode)
    print(mode, json.dumps({k: sorted(v) for k, v in results[mode].items()}))

# The synthetic environment-only marker is an intentional privacy regression canary:
# native HTML currently embeds the runner environment in metadata.
for mode in results:
    assert "metadata" in results[mode]["PROBE_ENV"], "Expected metadata exposure control absent"
    assert "metadata" in results[mode]["PROBE_ACTION"], "Expected action environment marker missing"
assert "title" in results["fill"]["PROBE_ACTION"], "Native fill must expose the synthetic action marker in a recorded title"
assert "title" not in results["evaluate"]["PROBE_ACTION"], "Alternative interaction must not expose the synthetic action marker in a recorded title"
assert "metadata" in results["metadata-control"]["PROBE_METADATA"], "Explicit metadata positive control absent"
for mode in ("fill", "evaluate"):
    assert not results[mode]["PROBE_METADATA"], "Explicit metadata marker leaked outside the positive control"
print("Synthetic report comparison, source attribution and metadata controls PASS")
