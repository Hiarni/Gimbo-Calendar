#!/usr/bin/env python3

from pathlib import Path
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
version = re.search(r'versionName = "([^"]+)"', (root / "app/build.gradle.kts").read_text()).group(1)
output = root / "artifacts"
output.mkdir(exist_ok=True)
apk = output / f"Gimbo-Calendar-{version}.apk"
release = root / "app/build/outputs/apk/release"
built = json.loads((release / "output-metadata.json").read_text())["elements"][0]["versionName"]
if built != version:
    sys.exit(f"Release-APK ist {built}, erwartet {version}: zuerst assembleRelease")
sdk = Path(os.environ.get("ANDROID_HOME") or Path(os.environ.get("LOCALAPPDATA", "")) / "Android/Sdk")
signer = sorted((sdk / "build-tools").glob("*/apksigner*"))
if not signer:
    sys.exit("apksigner nicht gefunden")
certs = subprocess.run([str(signer[-1]), "verify", "--print-certs", str(release / "app-release.apk")], capture_output=True, text=True, check=True).stdout
if "CN=Android Debug" in certs:
    sys.exit("Release-APK ist mit dem Debug-Schlüssel signiert")
shutil.copyfile(release / "app-release.apk", apk)
with (output / "SHA256SUMS").open("w") as checksums:
    checksums.write(f"{hashlib.sha256(apk.read_bytes()).hexdigest()}  {apk.name}\n")
print(f"APK: {apk.name} ({apk.stat().st_size / 1024 / 1024:.1f} MB)")
