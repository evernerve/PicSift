#!/usr/bin/env bash
# Makes the captures small without losing a pixel, then prints them into the job log as base64.
set -euo pipefail
cd "$1"
python3 - <<'PY'
from pathlib import Path
from PIL import Image
for p in Path(".").glob("*.png"):
    Image.open(p).convert("RGB").save(p.with_suffix(".webp"), lossless=True, method=4)
    p.unlink()
PY
echo "-----BEGIN DEMO-----"
tar czf - . | base64 -w 200
echo "-----END DEMO-----"
