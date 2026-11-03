package com.rok.mobileagent;

/** Conservative navigation-state inference from independently matched icon scores. */
public final class GameScreenDetector {
    public enum Screen { CITY, MAP, UNKNOWN }

    public static final float MIN_SCORE = 0.91f;
    public static final float MIN_MARGIN = 0.04f;

    private GameScreenDetector() {}

    /**
     * In the city the visible navigation control is 'map';
     * on the world map the visible navigation control is 'city'.
     * Require both known templates and a clear winner. Never guess from absence.
     */
    public static Screen classify(float mapScore, float cityScore,
                                  boolean hasMapTemplate, boolean hasCityTemplate) {
        if (!hasMapTemplate || !hasCityTemplate) return Screen.UNKNOWN;
        if (Float.isNaN(mapScore) || Float.isNaN(cityScore)) return Screen.UNKNOWN;
        if (mapScore >= MIN_SCORE && cityScore < MIN_SCORE
                && mapScore - cityScore >= MIN_MARGIN) return Screen.CITY;
        if (cityScore >= MIN_SCORE && mapScore < MIN_SCORE
                && cityScore - mapScore >= MIN_MARGIN) return Screen.MAP;
        return Screen.UNKNOWN;
    }
}
