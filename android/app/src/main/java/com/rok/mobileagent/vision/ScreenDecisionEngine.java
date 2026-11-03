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
        return resolve(map,city,hasMap,hasCity,profile,building,dialog,
                namedBuilding,namedScore,runnerUp,false,null);
    }

    public static Decision resolve(float map, float city, boolean hasMap, boolean hasCity,
                                   float profile, float building, float dialog,
                                   String namedBuilding, float namedScore, float runnerUp,
                                   boolean titleVerified, String runnerName) {
        MenuScreenDetector.Screen menu = MenuScreenDetector.classify(profile, building, dialog);

        // A specific building is separate evidence from the generic "building"
        // and "dialog" classifiers, which both score highly on common blue windows.
        boolean hasName=NamedBuilding.isBuildingName(namedBuilding);
        // A unique, user-trained title is stronger evidence of identity
        // than a nearly identical full-window frame from another building.
        // Still require plausible evidence that a building menu is open.
        boolean titleNamed = hasName && titleVerified && namedScore>=.965f
                && ((building>=.90f && building>=profile-.02f
                        && building>=dialog-.08f)
                    || (namedScore>=.985f && profile<.90f && dialog<.90f));
        boolean legacyNamed = hasName && !titleVerified
                && NamedBuilding.confident(namedScore,runnerUp,profile,dialog)
                && (building>=.90f || namedScore>=.975f);
        boolean named = titleNamed || legacyNamed;
        if (named) {
            String object = NamedBuilding.displayName(namedBuilding);
            return new Decision(Kind.BUILDING, object, "МЕНЮ ЗДАНИЯ — " + object,
                    titleVerified
                            ? "Независимый образец названия подтвердил " + namedBuilding
                                + " внутри области заголовка меню."
                            : "Определено по отдельному образцу " + namedBuilding
                                + "; конкурирующие здания значительно уступают.",
                    namedScore);
        }

        if (menu == MenuScreenDetector.Screen.PROFILE)
            return new Decision(Kind.PROFILE, "", "ПРОФИЛЬ ПРАВИТЕЛЯ",
                    "Совпадение с обученным заголовком профиля.", profile);
        if (menu == MenuScreenDetector.Screen.BUILDING)
            return new Decision(Kind.BUILDING, "", "МЕНЮ ЗДАНИЯ",
                    rejectionReason(namedBuilding,namedScore,runnerName,runnerUp,titleVerified),
                    building);
        if (menu == MenuScreenDetector.Screen.DIALOG)
            return new Decision(Kind.DIALOG, "", "ДИАЛОГОВОЕ ОКНО",
                    "Совпадение с обученным диалогом.", dialog);

        if (menu == MenuScreenDetector.Screen.UNCERTAIN)
            return new Decision(Kind.UNKNOWN, "", "НЕИЗВЕСТНО (возможное меню)",
                    rejectionReason(namedBuilding,namedScore,runnerName,runnerUp,titleVerified),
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

    private static String rejectionReason(String name, float score,
                                          String competing, float competitorScore,
                                          boolean titleVerified) {
        if (name == null) return "Нет уверенно распознанного конкретного здания.";
        if (competing != null && score - competitorScore < NamedBuilding.MIN_MARGIN
                && !titleVerified) {
            return String.format(java.util.Locale.US,
                    "Неоднозначно: %s %.3f и %s %.3f (разница %.3f). "
                    + "Сохрани уникальный заголовок как id_%s или id_%s.",
                    name,score,competing,competitorScore,score-competitorScore,
                    templateId(name),templateId(competing));
        }
        return "Образец " + name + " не прошёл проверку уверенности или типа окна.";
    }
    private static String templateId(String name) {
        String id=name.toLowerCase(java.util.Locale.ROOT);
        if(id.startsWith("building_"))id=id.substring("building_".length());
        return id.equals("cityhall")?"townhall":id;
    }

    private static float max(float... values) {
        float out = -1f;
        for (float v : values)
            if (!Float.isNaN(v) && !Float.isInfinite(v) && v > out) out = v;
        return out;
    }
}
