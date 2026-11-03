"""v0.1.8 compact overlay + deterministic read-only recommendations."""
from pathlib import Path
import sys

root = Path(sys.argv[1])
java = root / "app/src/main/java/com/rok/mobileagent"
(java/"FloatingPanel.java").write_text(Path("v018/FloatingPanel.java").read_text(encoding="utf8"), encoding="utf8")
(java/"RecommendationEngine.java").write_text(Path("v018/RecommendationEngine.java").read_text(encoding="utf8"), encoding="utf8")

def replace_once(path, old, new):
    text = path.read_text(encoding="utf8")
    count = text.count(old)
    if count != 1:
        raise RuntimeError(f"{path}: expected 1 code marker, got {count}: {old[:85]!r}")
    path.write_text(text.replace(old, new), encoding="utf8")

svc = java/"AgentAccessibilityService.java"
replace_once(svc,
    '''    private void recordScreenState(String message) {
        getSharedPreferences("agent", MODE_PRIVATE).edit()
                .putString("screen_state", message).apply();
    }
''',
    '''    private void recordScreenState(String message) {
        RecommendationEngine.Advice advice = RecommendationEngine.forScreenMessage(message);
        getSharedPreferences("agent", MODE_PRIVATE).edit()
                .putString("screen_state", message)
                .putString("recommendation_title", advice.title)
                .putString("recommendation_reason", advice.reason)
                .putLong("recommendation_timestamp", System.currentTimeMillis())
                .apply();
    }
''')

activity = java/"MainActivity.java"
replace_once(activity,
    '    private TextView screenView;\n',
    '    private TextView screenView;\n    private TextView recommendationView;\n')
replace_once(activity,
    '        main.addView(screenView);\n',
    '''        main.addView(screenView);
        recommendationView = text("Совет: сначала проверь экран", 13, Color.rgb(38, 60, 85));
        recommendationView.setPadding(dp(12), dp(9), dp(12), dp(9));
        recommendationView.setBackgroundColor(Color.rgb(244, 237, 218));
        main.addView(recommendationView);
        main.addView(text("Первый модуль решений даёт только подсказки по типу экрана. "
                + "Он не проверяет ресурсы и не делает касаний.", 12, Color.DKGRAY));
''')
replace_once(activity,
    '''        screenView.setText(getSharedPreferences("agent", MODE_PRIVATE)
                .getString("screen_state", "Экран: ещё не проверен"));''',
    '''        screenView.setText(getSharedPreferences("agent", MODE_PRIVATE)
                .getString("screen_state", "Экран: ещё не проверен"));
        String adviceTitle = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("recommendation_title", "Сначала определи экран");
        String adviceReason = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("recommendation_reason", "Рекомендация появится после нового снимка.");
        recommendationView.setText("Совет: " + adviceTitle + "\\n" + adviceReason);''')
replace_once(activity,
    '''        main.addView(text("Панель работает через уже включённый сервис специальных возможностей, "''',
    '''        main.addView(text("Компактная панель обновлена в v0.1.8. Нажми «Анализ + совет», "
                + "чтобы получить свежий снимок и рекомендацию без игровых действий.",
                12, Color.DKGRAY));
        main.addView(text("Панель работает через уже включённый сервис специальных возможностей, "''')
print("v0.1.8 compact overlay and read-only recommendations added")
