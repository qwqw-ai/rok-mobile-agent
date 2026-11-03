package com.rok.mobileagent.vision;

import com.rok.mobileagent.GameScreenDetector;
import com.rok.mobileagent.MenuScreenDetector;
import com.rok.mobileagent.NamedBuilding;

/**
 * Resolves screen type first, then an optional named building. Pure logic:
 * no Android UI, capture, gestures, or resource spending.
 */
public final class ScreenDecisionEngine {
    public enum Kind { CITY, MAP, PROFILE, BUILDING, DIALOG, UNKNOWN }

    public static final class Decision {
        public final Kind kind;
        public final String object;
        public final String label;
        public final String reason;
        public final float confidence;

        public Decision(Kind kind, String object, String label,
                        String reason, float confidence) {
            this.kind = kind;
            this.object = object;
            this.label = label;
            this.reason = reason;
            this.confidence = confidence;
        }
    }
    private ScreenDecisionEngine() {}

    public static Decision resolve(float map, float city, boolean hasMap, boolean hasCity,
                                   float profile, float building, float dialog,
                                   String namedBuilding, float namedScore, float runnerUp) {
        MenuScreenDetector.Screen menu = MenuScreenDetector.classify(profile, building, dialog);

        // A specific building is separate evidence from the generic "building"
        // and "dialog" classifiers, which both score highly on common blue windows.
        boolean named = NamedBuilding.isBuildingName(namedBuilding)
                && NamedBuilding.confident(namedScore, runnerUp, profile, dialog)
                && (building >= .90f || namedScore >= .975f);
        if (named) {
            String object = NamedBuilding.displayName(namedBuilding);
            return new Decision(Kind.BUILDING, object, "МЕНЮ ЗДАНИЯ — " + object,
                    "Определено по отдельному образцу " + namedBuilding
                            + "; общий шаблон окна не блокирует распознанное здание.",
                    namedScore);
        }

        if (menu == MenuScreenDetector.Screen.PROFILE)
            return new Decision(Kind.PROFILE, "", "ПРОФИЛЬ ПРАВИТЕЛЯ",
                    "Совпадение с обученным заголовком профиля.", profile);
        if (menu == MenuScreenDetector.Screen.BUILDING)
            return new Decision(Kind.BUILDING, "", "МЕНЮ ЗДАНИЯ",
                    namedBuilding == null ? "Тип окна распознан; конкретное здание не обучено."
                            : "Конкретный образец не прошёл проверку уверенности.",
                    building);
        if (menu == MenuScreenDetector.Screen.DIALOG)
            return new Decision(Kind.DIALOG, "", "ДИАЛОГОВОЕ ОКНО",
                    "Совпадение с обученным диалогом.", dialog);

        if (menu == MenuScreenDetector.Screen.UNCERTAIN)
            return new Decision(Kind.UNKNOWN, "", "НЕИЗВЕСТНО (возможное меню)",
                    namedBuilding == null ? "Общие шаблоны меню противоречат друг другу."
                            : "Кандидат " + namedBuilding
                                    + " отклонён из-за слабого или противоречивого совпадения.",
                    max(profile, building, dialog));

        GameScreenDetector.Screen nav =
                GameScreenDetector.classify(map, city, hasMap, hasCity);
        if (nav == GameScreenDetector.Screen.CITY)
            return new Decision(Kind.CITY, "", "ГОРОД",
                    "Найдена навигационная кнопка map.", map);
        if (nav == GameScreenDetector.Screen.MAP)
            return new Decision(Kind.MAP, "", "КАРТА",
                    "Найдена навигационная кнопка city.", city);
        return new Decision(Kind.UNKNOWN, "", "НЕИЗВЕСТНО",
                "Не хватило достоверных совпадений для определения игрового экрана.",
                max(map, city, profile, building, dialog));
    }

    private static float max(float... values) {
        float out = -1f;
        for (float v : values)
            if (!Float.isNaN(v) && !Float.isInfinite(v) && v > out) out = v;
        return out;
    }
}
