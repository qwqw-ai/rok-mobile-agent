package com.rok.mobileagent;

import java.util.Locale;

/** Strict allowlist/prefix for named building screenshot templates. */
public final class NamedBuilding {
    public static final float MIN_SCORE = .945f;
    // Named buildings are compared to other named buildings first.
    public static final float MIN_MARGIN = .035f;
    public static final float MIN_DIALOG_ADVANTAGE = .024f;
    private NamedBuilding() {}

    public static boolean isBuildingName(String name) {
        if (name == null || name.length() > 54) return false;
        if (BuildingCatalog.canonical(name) != null) return true;
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("building_") && lower.length() > 9) {
            return lower.substring(9).matches("[a-z0-9_]{2,40}");
        }
        switch (lower) {
            case "tavern":
            case "townhall":
            case "cityhall":
            case "farm":
            case "storehouse":
            case "academy":
            case "barracks":
            case "hospital":
            case "stable":
            case "archeryrange":
            case "range":
            case "workshop":
            case "camp":
                return true;
            default: return false;
        }
    }

    public static String displayName(String name) {
        if (name == null || !isBuildingName(name)) return "НЕИЗВЕСТНО";
        BuildingCatalog.Entry catalog=BuildingCatalog.get(name);
        if (catalog != null) return catalog.label.toUpperCase(Locale.ROOT);
        String raw = name.toLowerCase(Locale.ROOT);
        if (raw.startsWith("building_")) raw = raw.substring(9);
        switch (raw) {
            case "tavern": return "ТАВЕРНА";
            case "townhall":
            case "cityhall": return "РАТУША";
            case "farm": return "ФЕРМА";
            case "storehouse": return "СКЛАД";
            case "academy": return "АКАДЕМИЯ";
            case "barracks": return "КАЗАРМЫ";
            case "hospital": return "ГОСПИТАЛЬ";
            case "stable": return "КОНЮШНЯ";
            case "archeryrange":
            case "range": return "СТРЕЛЬБИЩЕ";
            case "workshop": return "МАСТЕРСКАЯ";
            case "camp": return "ЛАГЕРЬ";
            default: return raw.replace('_', ' ').toUpperCase(Locale.ROOT);
        }
    }

    public static boolean confident(float best, float second,
                                    float profileScore, float dialogScore) {
        if (Float.isNaN(best) || Float.isInfinite(best) || best < MIN_SCORE) return false;
        if (best - second < MIN_MARGIN) return false;
        if (best - profileScore < MIN_MARGIN) return false;
        // Generic dialog templates can match a building's shared blue frame.
        // Keep a smaller—but nonzero—lead over dialog evidence. 0.976 vs
        // 0.941 (TownHall field report) must pass; an actually stronger dialog
        // must still suppress the named building.
        return best - dialogScore >= MIN_DIALOG_ADVANTAGE;
    }
}
