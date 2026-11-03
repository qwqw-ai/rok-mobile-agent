package com.rok.mobileagent;

/** Shape/edge matcher for the lower-left navigation button. No network or ML required. */
public final class IlluminationMatcher {
    private IlluminationMatcher() {}
    /**
     * Match the INNER icon rather than the unstable game background surrounding it.
     * Screen position is constrained to the lower-left navigation control area.
     * Pearson luminance correlation resists additive/multiplicative brightness shifts;
     * normalized edge alignment resists day/night color casts.
     * Two independent shape checks reject visually different blue buttons.
     */
    public static PixelMatcher.Match findBottomLeftButton(int[] frame, int fw, int fh, int[] tpl, int tw, int th) {
        if (fw <= 0 || fh <= 0 || tw < 12 || th < 12 || tw > fw || th > fh
                || frame == null || tpl == null || frame.length < (long) fw * fh
                || tpl.length < (long) tw * th) return null;
        final int minY = Math.max(0, Math.round(fh * .52f));
        final int maxY = fh - th;
        final int maxX = Math.min(fw - tw, Math.round(fw * .30f));
        if (maxX < 0 || maxY < minY) return null;

        final int N = 9;
        final int K = N * N;
        int[] sampleX = new int[K], sampleY = new int[K];
        double[] templateLuma = new double[K], templateGx = new double[K], templateGy = new double[K];
        double sumT = 0, sumTT = 0, gradPowerT = 0;
        int k = 0;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int sx = Math.max(1, Math.min(tw - 2, Math.round((.20f + .60f * i / (N - 1)) * (tw - 1))));
                int sy = Math.max(1, Math.min(th - 2, Math.round((.20f + .60f * j / (N - 1)) * (th - 1))));
                sampleX[k] = sx;
                sampleY[k] = sy;
                int off = sy * tw + sx;
                double v = luminance(tpl[off]);
                double gx = luminance(tpl[off + 1]) - luminance(tpl[off - 1]);
                double gy = luminance(tpl[off + tw]) - luminance(tpl[off - tw]);
                templateLuma[k] = v;
                templateGx[k] = gx;
                templateGy[k] = gy;
                sumT += v;
                sumTT += v * v;
                gradPowerT += gx * gx + gy * gy;
                k++;
            }
        }
        double varianceT = sumTT - sumT * sumT / K;
        if (varianceT < 900 || gradPowerT < 1000) return null;

        PixelMatcher.Match best = new PixelMatcher.Match(0, 0, -1f);
        for (int y = minY; y <= maxY; y++) {
            for (int x = 0; x <= maxX; x++) {
                double sumF = 0, sumFF = 0, sumFT = 0;
                double gradDot = 0, gradPowerF = 0;
                for (int z = 0; z < K; z++) {
                    int pos = (y + sampleY[z]) * fw + x + sampleX[z];
                    double f = luminance(frame[pos]);
                    double gx = luminance(frame[pos + 1]) - luminance(frame[pos - 1]);
                    double gy = luminance(frame[pos + fw]) - luminance(frame[pos - fw]);
                    sumF += f;
                    sumFF += f * f;
                    sumFT += f * templateLuma[z];
                    gradDot += gx * templateGx[z] + gy * templateGy[z];
                    gradPowerF += gx * gx + gy * gy;
                }
                double varianceF = sumFF - sumF * sumF / K;
                if (varianceF < 900 || gradPowerF < 1000) continue;
                double correlation = (sumFT - sumF * sumT / K) / Math.sqrt(varianceF * varianceT);
                if (correlation < .79) continue;
                double edges = gradDot / Math.sqrt(gradPowerF * gradPowerT);
                if (edges < .67) continue;
                float score = (float) (.72 * (correlation + 1.) / 2. + .28 * (edges + 1.) / 2.);
                if (score > best.score) best = new PixelMatcher.Match(x, y, score);
            }
        }
        return best;
    }

    private static int luminance(int p) {
        return (((p >>> 16) & 255) * 77 + ((p >>> 8) & 255) * 150 + (p & 255) * 29) >>> 8;
    }
}
