import com.rok.mobileagent.RecommendationEngine;

public final class RecommendationEngineTest {
    private static void check(String input, String expectedTitleFragment, String name) {
        RecommendationEngine.Advice advice = RecommendationEngine.forScreenMessage(input);
        if (advice == null || advice.title == null || advice.reason == null
                || !advice.title.contains(expectedTitleFragment)) {
            throw new AssertionError(name + ": bad advice for " + input);
        }
        if (advice.reason.toLowerCase().contains("нажми купить") ||
                advice.reason.toLowerCase().contains("ресурсов хватает")) {
            throw new AssertionError(name + ": unsupported claim");
        }
    }
    public static void main(String[] args) {
        check("Экран: ГОРОД (map 0.990, city -1.000)", "очереди города", "city");
        check("Экран: КАРТА (map -1.000, city 0.974)", "сбор ресурсов", "map");
        check("Экран: ПРОФИЛЬ ПРАВИТЕЛЯ (profile 0.979)", "Вернись", "profile");
        check("Экран: МЕНЮ ЗДАНИЯ (building 0.982)", "условия улучшения", "building");
        check("Экран: ДИАЛОГОВОЕ ОКНО (dialog 0.989)", "диалог", "dialog");
        check("Экран: НЕИЗВЕСТНО (map -1.000)", "уточни", "unknown");
        check("Экран: проверка запланирована", "запланирован", "pending");
        check(null, "уточни", "null");
        check("Экран: ГОРОД", "уточни", "incomplete state without scores");
        System.out.println("RecommendationEngine: 9 cases passed");
    }
}
