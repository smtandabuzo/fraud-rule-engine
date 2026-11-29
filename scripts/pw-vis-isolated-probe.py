"""Inspect only synthetic diagnostic reports; never print values or raw reports."""
import base64
import io
import json
import os
import re
import zipfile
from pathlib import Path

markers = {k: os.environ[k] for k in ("PROBE_ACTION", "PROBE_METADATA", "PROBE_ENV")}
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

for mode in ("fill", "evaluate", "metadata-control"):
    found = inspect(Path(os.environ["PROBE_ROOT"]) / mode)
    print(mode, json.dumps({k: sorted(v) for k, v in found.items()}))
    assert not found["PROBE_ENV"], "Unexpected environment-only marker"
    if mode == "metadata-control":
        assert "metadata" in found["PROBE_METADATA"], "Metadata positive control missing"
    else:
        assert not found["PROBE_METADATA"], "Unexpected metadata marker"
print("Synthetic report comparison and metadata controls PASS")
