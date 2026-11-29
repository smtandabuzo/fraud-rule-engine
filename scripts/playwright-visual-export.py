"""Export only explicitly reviewed, byte-identical native Playwright reports.
No raw report is published by CI. Review is an independent prerequisite.
"""
import argparse
import hashlib
import io
import json
import re
import zipfile
import base64
from pathlib import Path

PHASES = ("integration", "reversal", "maker-checker-pre", "maker-checker-post")
LIMIT = 32 * 1024 * 1024
MARKERS = re.compile(rb'(?i)(eyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\.|-----BEGIN [A-Z ]*PRIVATE KEY-----|(?:access_token|refresh_token|id_token|client_secret|password|x-api-key)["\s]*[:=]\s*["\x27][^"\x27\s]{6,})')
PAYLOAD = re.compile(rb'data:application/zip;base64,([A-Za-z0-9+/=]+)')

def check(data, secrets, location="JSON_VALUE"):
    if any(s in data for s in secrets):
        raise ValueError("exact credential marker detected:" + location)
    if MARKERS.search(data):
        raise ValueError("credential pattern detected:" + location)

def inspect(root, secrets=()):
    if not secrets or any(len(s) < 6 for s in secrets):
        raise ValueError("explicit credential markers required")
    if root.is_symlink() or not root.is_dir() or {p.name for p in root.iterdir()} != set(PHASES):
        raise ValueError("unexpected report inventory")
    files = {}
    for phase in PHASES:
        folder = root / phase
        if folder.is_symlink() or not folder.is_dir():
            raise ValueError("invalid phase")
        # Current reports must be attachment-free. Future curated PNGs require
        # a separate reviewed export contract; never accept arbitrary binaries.
        if {p.name for p in folder.iterdir()} != {"index.html"}:
            raise ValueError("unexpected report attachment")
        path = folder / "index.html"
        if path.is_symlink() or not path.is_file() or not 0 < path.stat().st_size <= LIMIT:
            raise ValueError("invalid report file")
        data = path.read_bytes()
        matches = PAYLOAD.findall(data)
        if len(matches) != 1:
            raise ValueError("unknown native report format")
        check(data, secrets, phase + ":HTML")
        with zipfile.ZipFile(io.BytesIO(base64.b64decode(matches[0], validate=True))) as z:
            entries = z.infolist()
            if not entries or len(entries) > 1000 or sum(e.file_size for e in entries) > LIMIT:
                raise ValueError("invalid embedded archive size")
            names = [e.filename for e in entries]
            if len(set(names)) != len(names) or "report.json" not in names:
                raise ValueError("invalid embedded inventory")
            for e in entries:
                if not re.fullmatch(r"[A-Za-z0-9_.-]+\.json", e.filename):
                    raise ValueError("unexpected embedded attachment")
                raw = z.read(e)
                obj = json.loads(raw)
                # Classify matching values using only fixed field categories.
                def classify(value, category="OTHER"):
                    if isinstance(value, str):
                        if any(s in value.encode() for s in secrets):
                            raise ValueError("exact credential marker detected:" + phase + ":" + category)
                    elif isinstance(value, list):
                        for item in value: classify(item, category)
                    elif isinstance(value, dict):
                        for key, item in value.items():
                            classify(key, "JSON_KEY")
                            field = {"title": "TITLE", "message": "MESSAGE", "stdout": "STDOUT", "stderr": "STDERR", "params": "PARAMS", "metadata": "METADATA", "stack": "STACK", "snippet": "SNIPPET", "description": "DESCRIPTION"}.get(key, category)
                            classify(item, field)
                classify(obj)
                check(raw, secrets, phase + ":EMBEDDED_JSON")
                # Decode JSON escapes before checking strings.
                check(json.dumps(obj, ensure_ascii=False).encode(), secrets, phase + ":DECODED_JSON")
                def walk(value):
                    if isinstance(value, str):
                        check(value.encode(), secrets, phase + ":JSON_VALUE")
                    elif isinstance(value, list):
                        for item in value: walk(item)
                    elif isinstance(value, dict):
                        for key, item in value.items():
                            walk(key); walk(item)
                walk(obj)
        files[phase + "/index.html"] = data
    return files

def manifest(files):
    return {name: hashlib.sha256(data).hexdigest() for name, data in sorted(files.items())}

def export(root, approval, output, secrets):
    files = inspect(root, secrets)
    if set(approval) != {"run_id", "checkout_sha", "reviewer", "files"} or not re.fullmatch(r"[0-9]+", approval["run_id"]) or not re.fullmatch(r"[0-9a-f]{40}", approval["checkout_sha"]) or not approval["reviewer"].strip() or approval["files"] != manifest(files):
        raise ValueError("missing or mismatched independent review")
    if output.exists():
        raise ValueError("refuse existing output")
    # Construct completely in memory before writing; only inspected bytes leave.
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in files.items(): z.writestr(name, data)
        z.writestr("provenance.json", json.dumps(approval, indent=2))
        z.writestr("SHA256SUMS", "".join(f"{digest}  {name}\n" for name, digest in manifest(files).items()))
    with output.open("xb") as f: f.write(buf.getvalue())

def main():
    p = argparse.ArgumentParser()
    p.add_argument("root", type=Path)
    p.add_argument("--markers", required=True, type=Path, help="private file, one actual credential marker per line")
    p.add_argument("--approval", type=Path)
    p.add_argument("--output", type=Path)
    a = p.parse_args()
    try:
        secrets = tuple(s for s in a.markers.read_bytes().splitlines() if s)
        if a.approval and a.output:
            export(a.root, json.loads(a.approval.read_text()), a.output, secrets)
        elif not a.approval and not a.output:
            print(json.dumps(manifest(inspect(a.root, secrets)), indent=2))
        else:
            raise ValueError("approval and output must be supplied together")
    except Exception:
        p.exit(1, "DENIED: report export validation failed; no report content logged\n")

if __name__ == "__main__":
    main()
