"""v0.1.5: add conservative user-trained popup recognition to v0.1.4."""
from pathlib import Path
import sys

root = Path(sys.argv[1])
java = root / "app/src/main/java/com/rok/mobileagent"
(java / "MenuScreenDetector.java").write_text(
    Path("v015/MenuScreenDetector.java").read_text(encoding="utf-8"), encoding="utf-8")

def replace_once(path, old, new):
    original = path.read_text(encoding="utf-8")
    count = original.count(old)
    if count != 1:
        raise RuntimeError(f"{path}: expected 1 occurrence, got {count} for {old[:70]!r}")
    path.write_text(original.replace(old, new), encoding="utf-8")

activity = java / "MainActivity.java"
replace_once(activity,
    '        main.addView(heading("Сделать снимок и обучить кнопку"));',
    '''        main.addView(heading("Снимок и обучение кнопок / меню"));
        main.addView(text("Для определения меню сохрани отдельные образцы с именами profile "
                + "(заголовок профиля правителя), building (уникальный заголовок здания) "
                + "или dialog (уникальный заголовок окна). Выделяй характерный фрагмент "
                + "самого меню, не фон игры. Распознавание не выполняет касаний.",
                12, Color.DKGRAY));''')

replace_once(activity,
    '        main.addView(text("Проверка через 5 секунд: город, карта или неизвестно. "\n'
    '                + "Нужны сохранённые кнопки map и city. Касаний не будет.", 12, Color.DKGRAY));',
    '''        main.addView(text("Проверка через 5 секунд: профиль, здание, диалог, город, карта "
                + "или неизвестно. Образцы profile / building / dialog сохраняются отдельно. "
                + "Касаний не будет.", 12, Color.DKGRAY));''')

svc = java / "AgentAccessibilityService.java"
replace_once(svc,
    '''                    GameScreenDetector.Screen screen = GameScreenDetector.classify(
                            scoreMap, scoreCity, hasMap, hasCity);
                    String label = screen == GameScreenDetector.Screen.CITY ? "ГОРОД"
                            : screen == GameScreenDetector.Screen.MAP ? "КАРТА" : "НЕИЗВЕСТНО";
                    String detail = !hasMap || !hasCity
                            ? "Нужно обучить кнопки map и city"
                            : String.format(java.util.Locale.US,
                                    "map %.3f, city %.3f", scoreMap, scoreCity);
                    recordScreenState("Экран: " + label + " (" + detail + ")");
''',
    '''                    // Menu templates take precedence over underlying navigation icons.
                    float profileScore = menuScore(bitmap, "profile");
                    float buildingScore = menuScore(bitmap, "building");
                    float dialogScore = menuScore(bitmap, "dialog");
                    MenuScreenDetector.Screen menu = MenuScreenDetector.classify(
                            profileScore, buildingScore, dialogScore);
                    GameScreenDetector.Screen screen = GameScreenDetector.classify(
                            scoreMap, scoreCity, hasMap, hasCity);
                    String label;
                    switch (menu) {
                        case PROFILE: label = "ПРОФИЛЬ ПРАВИТЕЛЯ"; break;
                        case BUILDING: label = "МЕНЮ ЗДАНИЯ"; break;
                        case DIALOG: label = "ДИАЛОГОВОЕ ОКНО"; break;
                        case UNCERTAIN: label = "НЕИЗВЕСТНО (возможное меню)"; break;
                        default:
                            label = screen == GameScreenDetector.Screen.CITY ? "ГОРОД"
                                    : screen == GameScreenDetector.Screen.MAP ? "КАРТА" : "НЕИЗВЕСТНО";
                    }
                    String detail = String.format(java.util.Locale.US,
                            "map %.3f, city %.3f, profile %.3f, building %.3f, dialog %.3f",
                            scoreMap, scoreCity, profileScore, buildingScore, dialogScore);
                    recordScreenState("Экран: " + label + " (" + detail + ")");
''')

replace_once(svc,
    '    private float navigationScore(Bitmap bitmap, String name) {',
    '''    private float menuScore(Bitmap bitmap, String name) {
        float score = -1f;
        for (String variant : new String[]{name, name + "_night"}) {
            File file = templateFile(variant);
            if (!file.isFile()) continue;
            Bitmap template = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (template == null) continue;
            try {
                ScreenMatcher.Result match = ScreenMatcher.locate(bitmap, template, false);
                if (match != null) score = Math.max(score, match.score);
            } finally {
                template.recycle();
            }
        }
        return score;
    }

    private float navigationScore(Bitmap bitmap, String name) {''')

print("v0.1.5 menu detection patch applied")
