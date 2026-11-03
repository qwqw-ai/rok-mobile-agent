package com.rok.mobileagent.decision;

import com.rok.mobileagent.vision.ScreenDecisionEngine;

/**
 * A bounded, read-only proposal. Plans are never executed by this class.
 * Every proposal starts in REVIEW_REQUIRED: no automated in-game purchases,
 * upgrades, troops, or navigation are initiated.
 */
public final class TaskPlanner {
    public static final class Plan {
        public final String task;
        public final String status;
        public final String evidenceNeeded;
        public Plan(String task, String status, String evidenceNeeded) {
            this.task = task;
            this.status = status;
            this.evidenceNeeded = evidenceNeeded;
        }
    }
    private TaskPlanner() {}
    public static Plan plan(ScreenDecisionEngine.Decision screen) {
        switch(screen.kind) {
            case CITY:
                return new Plan("Проверить очередь строительства",
                    "ТРЕБУЕТ ПРОВЕРКИ", "Нужны данные об очереди, ресурсах и доступных зданиях.");
            case MAP:
                return new Plan("Проверить возможность сбора ресурсов",
                    "ТРЕБУЕТ ПРОВЕРКИ", "Нужны данные о свободных отрядах и месторождениях.");
            case BUILDING:
                return new Plan(screen.object.isEmpty()
                                ? "Определить здание и проверить улучшение"
                                : "Проверить улучшение: " + screen.object,
                    "ТРЕБУЕТ ПРОВЕРКИ", "Стоимость, уровень и требования пока не прочитаны.");
            case PROFILE:
                return new Plan("Вернуться к игровым задачам",
                    "ТРЕБУЕТ ПРОВЕРКИ", "Закрой профиль вручную для анализа города.");
            case DIALOG:
                return new Plan("Проверить диалог вручную",
                    "ТРЕБУЕТ ПРОВЕРКИ", "Назначение и последствия подтверждения неизвестны.");
            default:
                return new Plan("Уточнить текущий экран",
                    "ЗАБЛОКИРОВАНО", "Недостаточно надёжных данных для выбора действия.");
        }
    }
}
