package com.rok.mobileagent;

/**
 * First conservative, deterministic decision layer.
 * Suggestions are based solely on an explicitly recognized screen. It never
 * claims to know amounts of resources, build availability, or troop status.
 * This component never performs gestures or spends in-game resources.
 */
public final class RecommendationEngine {
    public static final class Advice {
        public final String title;
        public final String reason;
        Advice(String title, String reason) {
            this.title = title;
            this.reason = reason;
        }
    }

    private RecommendationEngine() {}

    public static Advice forScreenMessage(String message) {
        if (message == null) return unverified();
        if (message.startsWith("Экран: ГОРОД (")) {
            return new Advice("Проверь очереди города",
                    "Начни с ратуши и обучения войск. Доступность улучшений и ресурсы ещё не проверены.");
        }
        if (message.startsWith("Экран: КАРТА (")) {
            return new Advice("Проверь сбор ресурсов на карте",
                    "Посмотри свободные отряды и месторождения вручную. Бот пока не видит доступность армий.");
        }
        if (message.startsWith("Экран: ПРОФИЛЬ ПРАВИТЕЛЯ (")) {
            return new Advice("Вернись к игровым задачам",
                    "Профиль распознан. Закрой его вручную, чтобы проверить задачи города.");
        }
        if (message.startsWith("Экран: МЕНЮ ЗДАНИЯ — ")) {
            int end = message.indexOf(" (");
            String building = end > 0
                    ? message.substring("Экран: МЕНЮ ЗДАНИЯ — ".length(), end) : "здание";
            return new Advice("Проверь улучшение: " + building,
                    "Здание распознано по шаблону. Стоимость, очередь и ресурсы ещё не прочитаны.");
        }
        if (message.startsWith("Экран: МЕНЮ ЗДАНИЯ (")) {
            return new Advice("Проверь условия улучшения",
                    "Меню распознано, но название, требования и стоимость ещё не подтверждены.");
        }
        if (message.startsWith("Экран: ДИАЛОГОВОЕ ОКНО (")) {
            return new Advice("Прочитай диалог перед действием",
                    "Назначение окна не известно. Автоматически подтверждать его небезопасно.");
        }
        if (message.startsWith("Экран: проверка запланирована")) {
            return new Advice("Анализ экрана запланирован",
                    "Рекомендация появится после свежего снимка игры.");
        }
        return unverified();
    }

    private static Advice unverified() {
        return new Advice("Сначала уточни экран",
                "Состояние не определено уверенно; предложить конкретное действие пока нельзя.");
    }
}
