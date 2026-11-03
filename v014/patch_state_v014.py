"""Add a read-only screen-state check to the original Android source tree."""
from pathlib import Path
import sys

root = Path(sys.argv[1])
java = root / "app/src/main/java/com/rok/mobileagent"
src = Path("v014/GameScreenDetector.java").read_text(encoding="utf-8")
(java / "GameScreenDetector.java").write_text(src, encoding="utf-8")

def replace_once(path, old, new):
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"{path}: expected 1 match, found {count} for {old[:72]!r}")
    path.write_text(text.replace(old, new), encoding="utf-8")

activity = java / "MainActivity.java"
replace_once(activity,
    '    private TextView statusView;\n',
    '    private TextView statusView;\n    private TextView screenView;\n')
replace_once(activity,
    '        main.addView(statusView);\n        main.addView(space(12));',
    '''        main.addView(statusView);
        main.addView(space(8));
        screenView = text("Экран: ещё не проверен", 14, Color.rgb(28, 52, 80));
        screenView.setPadding(dp(12), dp(10), dp(12), dp(10));
        screenView.setBackgroundColor(Color.rgb(231, 238, 244));
        main.addView(screenView);
        main.addView(button("Определить экран (без касаний)", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc == null) { toast("Сначала включи сервис"); return; }
            svc.detectGameScreenAfterLaunch();
            openGame();
        }));
        main.addView(text("Проверка через 5 секунд: город, карта или неизвестно. "
                + "Нужны сохранённые кнопки map и city. Касаний не будет.", 12, Color.DKGRAY));
        main.addView(space(12));''')
replace_once(activity,
    '        statusView.setText((connected ? "Сервис: ВКЛЮЧЁН" : "Сервис: ВЫКЛЮЧЕН") + "\\n" + status);',
    '''        statusView.setText((connected ? "Сервис: ВКЛЮЧЁН" : "Сервис: ВЫКЛЮЧЕН") + "\\n" + status);
        screenView.setText(getSharedPreferences("agent", MODE_PRIVATE)
                .getString("screen_state", "Экран: ещё не проверен"));''')

svc = java / "AgentAccessibilityService.java"
marker = '    public void runSequence(List<String> targets) {'
code = '''    /** Read-only: inspect the active RoK screenshot without performing any gestures. */
    public void detectGameScreenAfterLaunch() {
        if (running) { status("Сначала останови сценарий"); return; }
        final int local = ++token;
        recordScreenState("Экран: проверка запланирована");
        status("Через 5 секунд определю экран без касаний");
        handler.postDelayed(() -> {
            if (local != token) return;
            if (!onGame()) {
                recordScreenState("Экран: НЕИЗВЕСТНО (игра не на переднем плане)");
                status("Проверка экрана отменена: игра не на переднем плане");
                return;
            }
            grabScreen(bitmap -> {
                if (local != token) { bitmap.recycle(); return; }
                try {
                    // Save the exact frame used for classification for troubleshooting.
                    try (FileOutputStream out = new FileOutputStream(screenshotFile())) {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    }
                    boolean hasMap = hasTemplateVariant("map");
                    boolean hasCity = hasTemplateVariant("city");
                    float scoreMap = hasMap ? navigationScore(bitmap, "map") : -1f;
                    float scoreCity = hasCity ? navigationScore(bitmap, "city") : -1f;
                    GameScreenDetector.Screen screen = GameScreenDetector.classify(
                            scoreMap, scoreCity, hasMap, hasCity);
                    String label = screen == GameScreenDetector.Screen.CITY ? "ГОРОД"
                            : screen == GameScreenDetector.Screen.MAP ? "КАРТА" : "НЕИЗВЕСТНО";
                    String detail = !hasMap || !hasCity
                            ? "Нужно обучить кнопки map и city"
                            : String.format(java.util.Locale.US,
                                    "map %.3f, city %.3f", scoreMap, scoreCity);
                    recordScreenState("Экран: " + label + " (" + detail + ")");
                    status("Проверка экрана выполнена без касаний");
                } catch (Exception e) {
                    recordScreenState("Экран: НЕИЗВЕСТНО (ошибка распознавания)");
                    status("Ошибка определения экрана: " + e.getClass().getSimpleName());
                } finally {
                    bitmap.recycle();
                }
            }, err -> {
                if (local != token) return;
                recordScreenState("Экран: НЕИЗВЕСТНО (ошибка снимка)");
                status("Ошибка снимка: " + err);
            });
        }, 5000);
    }

    private void recordScreenState(String message) {
        getSharedPreferences("agent", MODE_PRIVATE).edit()
                .putString("screen_state", message).apply();
    }

    private boolean hasTemplateVariant(String name) {
        return templateFile(name).isFile() || templateFile(name + "_night").isFile();
    }

    private float navigationScore(Bitmap bitmap, String name) {
        float score = -1f;
        for (String variant : new String[]{name, name + "_night"}) {
            File file = templateFile(variant);
            if (!file.isFile()) continue;
            Bitmap template = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (template == null) continue;
            try {
                ScreenMatcher.Result match = ScreenMatcher.locate(bitmap, template, true);
                if (match != null) score = Math.max(score, match.score);
            } finally {
                template.recycle();
            }
        }
        return score;
    }

'''
replace_once(svc, marker, code + marker)
print("Added read-only game screen state detection")
