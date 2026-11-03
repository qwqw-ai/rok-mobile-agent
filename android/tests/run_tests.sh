#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
javac -d "$classes" \
  "$root/app/src/main/java/com/rok/mobileagent/PixelMatcher.java" \
  "$root/tests/PixelMatcherTest.java"
java -cp "$classes" PixelMatcherTest
