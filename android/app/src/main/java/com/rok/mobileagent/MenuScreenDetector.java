package com.rok.mobileagent;

/**
 * Conservative recognition of user-trained menu header templates.
 * A menu always has priority over city/map navigation, so an open popup
 * is not accidentally treated as an unobstructed world/city screen.
 */
public final class MenuScreenDetector {
    public enum Screen { NONE, PROFILE, BUILDING, DIALOG, UNCERTAIN }
    public static final float MIN_MENU_SCORE = 0.94f;
    public static final float MIN_MARGIN = 0.045f;
    public static final float UNCERTAIN_SCORE = 0.90f;

    private MenuScreenDetector() {}

    public static Screen classify(float profile, float building, float dialog) {
        float[] scores = new float[] {profile, building, dialog};
        int winner = -1;
        float first = -1f, second = -1f;
        for (int i = 0; i < scores.length; i++) {
            float s = scores[i];
            if (Float.isNaN(s) || Float.isInfinite(s)) continue;
            if (s > first) {
                second = first;
                first = s;
                winner = i;
            } else if (s > second) {
                second = s;
            }
        }
        if (first < UNCERTAIN_SCORE) return Screen.NONE;
        if (first < MIN_MENU_SCORE || first - second < MIN_MARGIN) return Screen.UNCERTAIN;
        if (winner == 0) return Screen.PROFILE;
        if (winner == 1) return Screen.BUILDING;
        if (winner == 2) return Screen.DIALOG;
        return Screen.NONE;
    }
}
