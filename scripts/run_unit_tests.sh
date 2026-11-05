#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
S="$ROOT/android/app/src/main/java/com/rok/mobileagent"
TESTS="$ROOT/android/tests"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

javac -encoding UTF-8 -d "$OUT" \
  "$S/PixelMatcher.java" \
  "$S/IlluminationMatcher.java" \
  "$S/GameScreenDetector.java" \
  "$S/MenuScreenDetector.java" \
  "$S/BuildingCatalog.java" \
  "$S/MarkerGeometry.java" \
  "$S/MarkerTrackingGate.java" \
  "$S/NamedBuilding.java" \
  "$S/RecommendationEngine.java" \
  "$S/vision/ScreenDecisionEngine.java" \
  "$S/vision/BuildingTitleEvidence.java" \
  "$S/vision/BuildingTitleGeometry.java" \
  "$S/vision/SceneQualityGate.java" \
  "$S/vision/SceneLighting.java" \
  "$S/decision/TargetLockGate.java" \
  "$S/decision/BuildingNameResolver.java" \
  "$S/decision/CityProbePlan.java" \
  "$S/decision/TaskPlanner.java" \
  "$S/diagnostics/EventJournal.java" \
  "$TESTS/"*.java

for test in PixelMatcherTest LightingMatcherTest GameScreenDetectorTest \
    MenuScreenDetectorTest NamedBuildingTest BuildingCatalogTest MarkerGeometryTest MarkerTrackingGateTest RecommendationEngineTest \
    ScreenDecisionEngineTest BuildingTitleEvidenceTest BuildingTitleGeometryTest SceneQualityGateTest SceneLightingTest TargetLockGateTest BuildingNameResolverTest CityProbePlanTest TaskPlannerTest EventJournalTest; do
  echo "==> $test"
  java -cp "$OUT" "$test"
done
