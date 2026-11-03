"""Prepare the selected Android project release without modifying the source ZIP.

Usage: python3 prepare_version.py project 0.1.1 2
"""
from pathlib import Path
import re
import sys

if len(sys.argv) != 4:
    raise SystemExit("Usage: python3 prepare_version.py <project-directory> <version-name> <version-code>")

root = Path(sys.argv[1])
version = sys.argv[2]
code = int(sys.argv[3])
if not re.fullmatch(r"\d+\.\d+\.\d+", version) or code < 1:
    raise SystemExit("Invalid release version")

gradle = root / "app/build.gradle"
source = gradle.read_text(encoding="utf-8")
source, ncode = re.subn(r"(?m)^(\s*versionCode\s+)\d+\s*$", lambda m: m.group(1) + str(code), source)
source, nname = re.subn(r"(?m)^(\s*versionName\s+)['\"][^'\"]+['\"]\s*$",
                        lambda m: m.group(1) + "'" + version + "'", source)
if ncode != 1 or nname != 1:
    raise RuntimeError("Could not uniquely set Android versionCode/versionName")
gradle.write_text(source, encoding="utf-8")

activity = root / "app/src/main/java/com/rok/mobileagent/MainActivity.java"
source = activity.read_text(encoding="utf-8")
source, ntitle = re.subn(r'RoK Mobile Agent 0\.1(?=", 24, Color\.rgb)', "RoK Mobile Agent " + version, source)
if ntitle != 1:
    raise RuntimeError("Could not locate app UI version heading")
activity.write_text(source, encoding="utf-8")

print(f"Release prepared: RoK Mobile Agent v{version} (Android versionCode {code})")
