package com.rok.mobileagent.vision;

/**
 * Conservative tie breaker for names of visually similar building windows.
 * The text/title evidence is independent of the large, mostly shared blue menu.
 * No click/action is ever performed by this classifier.
 */
public final class BuildingTitleEvidence {
    public static final float MIN_EXPLICIT_SCORE = .950f;
    public static final float MIN_DERIVED_SCORE = .970f;
    public static final float MIN_TITLE_LEAD = .035f;

    public static final class Reading {
        public final float score;
        public final boolean explicit;
        public final boolean locatedInTitleBand;
        public Reading(float score, boolean explicit, boolean locatedInTitleBand) {
            this.score=score;
            this.explicit=explicit;
            this.locatedInTitleBand=locatedInTitleBand;
        }
        public boolean reliable() {
            return locatedInTitleBand && !Float.isNaN(score) && !Float.isInfinite(score)
                    && score >= (explicit ? MIN_EXPLICIT_SCORE : MIN_DERIVED_SCORE);
        }
    }

    private BuildingTitleEvidence() {}

    /** Return 1 or 2 only when one title has independent, decisive evidence. */
    public static int winner(Reading first, Reading second) {
        float a=first!=null && first.reliable() ? first.score : -1f;
        float b=second!=null && second.reliable() ? second.score : -1f;
        if (a<0f && b<0f) return 0;
        if (a<0f && b>=0f) return 2;
        if (b<0f && a>=0f) return 1;
        if (a-b>=MIN_TITLE_LEAD) return 1;
        if (b-a>=MIN_TITLE_LEAD) return 2;
        return 0;
    }
}
