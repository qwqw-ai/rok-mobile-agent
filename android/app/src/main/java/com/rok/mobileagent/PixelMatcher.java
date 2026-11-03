package com.rok.mobileagent;

/** Dependency-free sampled RGB template matcher; input pixel arrays are ARGB row-major. */
public final class PixelMatcher {
    private PixelMatcher() {}

    public static final class Match {
        public final int left, top;
        public final float score;
        public Match(int left, int top, float score) {
            this.left = left;
            this.top = top;
            this.score = score;
        }
    }

    public static Match find(int[] frame, int fw, int fh, int[] tpl, int tw, int th) {
        if (fw <= 0 || fh <= 0 || tw < 8 || th < 8 || tw > fw || th > fh
                || frame == null || tpl == null || frame.length < fw * fh || tpl.length < tw * th) {
            return null;
        }
        // Scan every position: coarse striding misses small buttons after a 1-pixel shift.
        // The screen has already been resized to <=600px by ScreenMatcher.
        Match best = new Match(0, 0, -1f);
        for (int y = 0; y <= fh - th; y++) {
            for (int x = 0; x <= fw - tw; x++) {
                float score = scoreAt(frame, fw, tpl, tw, th, x, y, 9);
                if (score > best.score) best = new Match(x, y, score);
                if (score >= .99999f) return best;
            }
        }
        // Re-evaluate the winning area with denser samples.
        Match fine = new Match(best.left, best.top, -1f);
        for (int y = Math.max(0, best.top - 1); y <= Math.min(fh - th, best.top + 1); y++) {
            for (int x = Math.max(0, best.left - 1); x <= Math.min(fw - tw, best.left + 1); x++) {
                float score = scoreAt(frame, fw, tpl, tw, th, x, y, 15);
                if (score > fine.score) fine = new Match(x, y, score);
            }
        }
        return fine;
    }

    private static float scoreAt(int[] frame, int fw, int[] tpl, int tw, int th,
                                 int x, int y, int sampleCount) {
        long diff = 0;
        for (int j = 0; j < sampleCount; j++) {
            int py = (int) ((long) j * (th - 1) / (sampleCount - 1));
            int baseFrame = (y + py) * fw + x;
            int baseTpl = py * tw;
            for (int i = 0; i < sampleCount; i++) {
                int px = (int) ((long) i * (tw - 1) / (sampleCount - 1));
                int a = frame[baseFrame + px];
                int b = tpl[baseTpl + px];
                diff += Math.abs(((a >>> 16) & 0xff) - ((b >>> 16) & 0xff));
                diff += Math.abs(((a >>> 8) & 0xff) - ((b >>> 8) & 0xff));
                diff += Math.abs((a & 0xff) - (b & 0xff));
            }
        }
        return 1.0f - (float) diff / (sampleCount * sampleCount * 3f * 255f);
    }

    /** Restrict city/map button recognition to the actual lower-left UI region.
     * Center-weighted contrast normalization is less affected by day/night tint
     * and the scene behind the button. No click occurs below the score cutoff. */
    public static Match findBottomLeftButton(int[] frame, int fw, int fh, int[] tpl, int tw, int th) {
        if (fw <= 0 || fh <= 0 || tw < 8 || th < 8 || tw > fw || th > fh
                || frame == null || tpl == null || frame.length < fw * fh || tpl.length < tw * th) {
            return null;
        }
        int minY = Math.max(0, Math.round(fh * .57f));
        int maxY = fh - th;
        int maxX = Math.min(fw - tw, Math.round(fw * .28f));
        if (maxX < 0 || minY > maxY) return null;
        final int N = 9;
        final int K = N * N;
        int[] px = new int[K], py = new int[K], ty = new int[K];
        double sumT = 0, sumT2 = 0;
        int k = 0;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int xx = Math.round((.12f + .76f * i / (N - 1)) * (tw - 1));
                int yy = Math.round((.12f + .76f * j / (N - 1)) * (th - 1));
                px[k] = xx;
                py[k] = yy;
                int y = luminance(tpl[yy * tw + xx]);
                ty[k] = y;
                sumT += y;
                sumT2 += (double) y * y;
                k++;
            }
        }
        double varT = sumT2 - sumT * sumT / K;
        if (varT < 2500) return null;
        Match best = new Match(0, 0, -1f);
        for (int y = minY; y <= maxY; y++) {
            for (int x = 0; x <= maxX; x++) {
                double sumF = 0, sumF2 = 0, sumFT = 0;
                long colorDiff = 0;
                for (int z = 0; z < K; z++) {
                    int f = frame[(y + py[z]) * fw + x + px[z]];
                    int t = tpl[py[z] * tw + px[z]];
                    int v = luminance(f);
                    sumF += v;
                    sumF2 += (double) v * v;
                    sumFT += (double) v * ty[z];
                    colorDiff += Math.abs(((f >>> 16) & 255) - ((t >>> 16) & 255));
                    colorDiff += Math.abs(((f >>> 8) & 255) - ((t >>> 8) & 255));
                    colorDiff += Math.abs((f & 255) - (t & 255));
                }
                double varF = sumF2 - sumF * sumF / K;
                if (varF < 2500) continue;
                double normalized = (sumFT - sumF * sumT / K) / Math.sqrt(varF * varT);
                float color = 1f - colorDiff / (K * 3f * 255f);
                if (normalized < .80 || color < .63f) continue;
                float shape = (float) Math.max(0, Math.min(1, (normalized + 1) * .5));
                float score = .88f * shape + .12f * color;
                if (score > best.score) best = new Match(x, y, score);
            }
        }
        return best;
    }

    private static int luminance(int p) {
        return (((p >>> 16) & 255) * 77 + ((p >>> 8) & 255) * 150 + (p & 255) * 29) >>> 8;
    }
}
