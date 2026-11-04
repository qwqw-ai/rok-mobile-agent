package com.rok.mobileagent.decision;

/**
 * Fail-closed evidence gate for exactly one user-requested, reversible tap.
 * Confidence is a heuristic quality score, not a calibrated probability.
 * This gate cannot identify a building by itself: the caller must pass only
 * independently verified observations of the user-selected scene anchor.
 */
public final class TargetLockGate {
    private TargetLockGate() {}

    public static final class Reading {
        public final float x,y,quality;
        public final int inliers;
        public final boolean contextual;
        public final long capturedAtMs;
        public Reading(float x,float y,float quality,int inliers,boolean contextual,
                       long capturedAtMs) {
            this.x=x;this.y=y;this.quality=quality;this.inliers=inliers;
            this.contextual=contextual;this.capturedAtMs=capturedAtMs;
        }
    }

    public static final class Decision {
        public final boolean allowed;
        public final String reason;
        private Decision(boolean allowed,String reason) {
            this.allowed=allowed;this.reason=reason;
        }
    }

    public static Decision mayTap(Reading first,Reading second,boolean activeGame) {
        if(!activeGame)return deny("Rise of Kingdoms не на переднем плане");
        if(first==null||second==null)return deny("нет двух независимых кадров");
        if(!valid(first)||!valid(second))return deny("недостаточно надёжная привязка к зданию");
        long dt=second.capturedAtMs-first.capturedAtMs;
        if(dt<350||dt>4500)return deny("устаревшие или повторные наблюдения");
        if(Math.abs(first.x-second.x)>.025f||Math.abs(first.y-second.y)>.04f)
            return deny("здание переместилось между кадрами");
        // Never tap top HUD, premium buttons, menu bar, or left overlay.
        if(second.x<.26f||second.x>.88f||second.y<.18f||second.y>.80f)
            return deny("объект слишком близко к игровой панели");
        return new Decision(true,"два согласованных подтверждения сцены");
    }

    private static boolean valid(Reading reading) {
        return reading.contextual && reading.inliers>=24 &&
                Float.isFinite(reading.quality) && reading.quality>=.955f &&
                Float.isFinite(reading.x)&&Float.isFinite(reading.y) &&
                reading.x>=0&&reading.x<=1&&reading.y>=0&&reading.y<=1;
    }
    private static Decision deny(String reason) {return new Decision(false,reason);}
}
