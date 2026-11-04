package com.rok.mobileagent.vision;

/**
 * Conservative evidence gate for geometrically verified scene/crop matches.
 * A large number of raw descriptor matches alone never confirms a building.
 * Pure Java so the failure cases run in CI without Android or OpenCV.
 */
public final class SceneQualityGate {
    private SceneQualityGate() {}

    public static final class Verdict {
        public final boolean accepted;
        public final float confidence;
        public final String reason;
        private Verdict(boolean accepted, float confidence, String reason) {
            this.accepted=accepted; this.confidence=confidence; this.reason=reason;
        }
    }

    /**
     * scene means a whole-city reference with surrounding context. A crop has
     * less disambiguating evidence, so its inlier fraction must be higher.
     * coverage is the X/Y span of RANSAC inliers relative to the reference.
     */
    public static Verdict check(boolean scene, int rawPairs, int inliers,
                                double medianError, double coverageX,
                                double coverageY, double scale) {
        int requiredPairs=scene ? 24 : 15;
        int requiredInliers=scene ? 16 : 12;
        double requiredRatio=scene ? .48 : .70;
        double requiredCoverage=scene ? .13 : .21;
        double maxError=scene ? 3.8 : 2.6;
        if(rawPairs<requiredPairs || inliers<requiredInliers || inliers>rawPairs)
            return reject("мало подтверждённых ключевых точек");
        if(!finite(medianError)||!finite(coverageX)||!finite(coverageY)||!finite(scale))
            return reject("недействительная геометрия");
        if(inliers/(double)rawPairs<requiredRatio)
            return reject("слишком много противоречивых признаков");
        if(coverageX<requiredCoverage||coverageY<requiredCoverage)
            return reject("ключевые точки сосредоточены в маленькой области");
        if(medianError>maxError||medianError<0)
            return reject("ошибка проекции слишком велика");
        if(scale < (scene?.47:.72) || scale > (scene?2.10:1.45))
            return reject("недостоверное изменение масштаба");

        double fraction=inliers/(double)rawPairs;
        double support=Math.min(1.,inliers/(scene?85.:35.));
        double geometric=Math.max(0.,1.-medianError/maxError);
        double spread=Math.min(1.,Math.min(coverageX,coverageY)/(scene?.30:.42));
        double strength=.24*fraction+.29*support+.27*geometric+.20*spread;
        // This is a heuristic quality indicator, not a calibrated probability.
        float score=(float)Math.min(.998,.955+.043*strength);
        return new Verdict(true,score,scene?"сцена подтверждена":"фрагмент подтверждён");
    }

    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    private static Verdict reject(String reason){return new Verdict(false,0f,reason);}
}
