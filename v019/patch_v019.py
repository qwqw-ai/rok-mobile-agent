"""v0.1.9: recognize previously saved Tavern template and new building_* labels."""
from pathlib import Path
import sys

root=Path(sys.argv[1])
java=root/"app/src/main/java/com/rok/mobileagent"
(java/"NamedBuilding.java").write_text(
    Path("v019/NamedBuilding.java").read_text(encoding="utf8"), encoding="utf8")

def once(path, old, new):
    body=path.read_text(encoding="utf8")
    n=body.count(old)
    if n!=1: raise RuntimeError(f"{path}: missing/ambiguous patch marker (found {n}): {old[:90]!r}")
    path.write_text(body.replace(old,new),encoding="utf8")

svc=java/"AgentAccessibilityService.java"
once(svc,
'''                    MenuScreenDetector.Screen menu = MenuScreenDetector.classify(
                            profileScore, buildingScore, dialogScore);
''',
'''                    MenuScreenDetector.Screen menu = MenuScreenDetector.classify(
                            profileScore, buildingScore, dialogScore);
                    BuildingMatch namedBuilding = findNamedBuilding(bitmap);
''')
once(svc,
'''                    switch (menu) {
                        case PROFILE: label = "ПРОФИЛЬ ПРАВИТЕЛЯ"; break;''',
'''                    if (namedBuilding != null && NamedBuilding.confident(
                            namedBuilding.score, namedBuilding.runnerUp, profileScore, dialogScore)) {
                        label = "МЕНЮ ЗДАНИЯ — " + NamedBuilding.displayName(namedBuilding.name);
                    } else switch (menu) {
                        case PROFILE: label = "ПРОФИЛЬ ПРАВИТЕЛЯ"; break;''')
once(svc,
'''                    recordScreenState("Экран: " + label + " (" + detail + ")");''',
'''                    if (namedBuilding != null) {
                        detail += String.format(java.util.Locale.US,
                                ", образец %s %.3f", namedBuilding.name, namedBuilding.score);
                    }
                    recordScreenState("Экран: " + label + " (" + detail + ")");''')
once(svc,
'''    private float menuScore(Bitmap bitmap, String name) {''',
'''    /** Template folder is derived from templateFile(), never guessed.
     * Only names matching the named-building convention are considered. */
    private static final class BuildingMatch {
        final String name;
        final float score;
        final float runnerUp;
        BuildingMatch(String name, float score, float runnerUp) {
            this.name = name;
            this.score = score;
            this.runnerUp = runnerUp;
        }
    }

    private BuildingMatch findNamedBuilding(Bitmap bitmap) {
        File sample = templateFile("building");
        File folder = sample.getParentFile();
        if (folder == null || !folder.isDirectory()) return null;
        String fileExample = sample.getName();
        if (!fileExample.startsWith("building")) return null;
        String suffix = fileExample.substring("building".length());
        if (suffix.isEmpty()) return null;
        File[] candidates = folder.listFiles();
        if (candidates == null) return null;
        float best = -1f, runner = -1f;
        String bestName = null;
        for (File file : candidates) {
            if (!file.isFile()) continue;
            String filename = file.getName();
            if (!filename.endsWith(suffix) || filename.length() <= suffix.length()) continue;
            String name = filename.substring(0, filename.length() - suffix.length());
            // Skip night image alone: the base name will handle both variants.
            if (name.endsWith("_night")) continue;
            if (!NamedBuilding.isBuildingName(name)) continue;
            float score = menuScore(bitmap, name);
            if (score > best) {
                runner = best;
                best = score;
                bestName = name;
            } else if (score > runner) {
                runner = score;
            }
        }
        return bestName == null ? null : new BuildingMatch(bestName, best, runner);
    }

    private float menuScore(Bitmap bitmap, String name) {''')

engine=java/"RecommendationEngine.java"
once(engine,
'''        if (message.startsWith("Экран: МЕНЮ ЗДАНИЯ (")) {
            return new Advice("Проверь условия улучшения",
                    "Здание распознано, но бот пока не считывает уровень, требования и стоимость.");
        }
''',
'''        if (message.startsWith("Экран: МЕНЮ ЗДАНИЯ")) {
            if (message.startsWith("Экран: МЕНЮ ЗДАНИЯ — ТАВЕРНА (")) {
                return new Advice("Проверь улучшение таверны",
                        "Открыта таверна. Проверь требования вручную; бот не считывает точные ресурсы.");
            }
            return new Advice("Проверь условия улучшения",
                    "Здание или его меню распознано, но требования и стоимость ещё не считываются.");
        }
''')

panel=java/"FloatingPanel.java"
once(panel,'RoK Agent 0.1.8','RoK Agent 0.1.9')
activity=java/"MainActivity.java"
once(activity,
'''        main.addView(text("Для определения меню сохрани отдельные образцы с именами profile "
''',
'''        main.addView(text("Для конкретных зданий сохраняй образцы как Tavern "
                + "или building_tavern / building_townhall / building_farm. "
                + "После сохранения обязательно нажми «Анализ + совет».",
                12, Color.DKGRAY));
        main.addView(text("Для определения меню сохрани отдельные образцы с именами profile "
''')

print("v0.1.9 recognizes Tavern and building_* templates and gives named advice")
