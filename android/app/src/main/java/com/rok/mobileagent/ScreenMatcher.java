package com.rok.mobileagent;

import android.graphics.Bitmap;

/** Downscales both screen and template equally, then maps the match back to display pixels. */
public final class ScreenMatcher {
    private ScreenMatcher() {}

    public static final class Result {
        public final int x, y;
        public final float score;
        Result(int x, int y, float score) { this.x = x; this.y = y; this.score = score; }
    }

    public static Result locate(Bitmap screen, Bitmap template) {
        return locate(screen, template, false);
    }

    public static Result locate(Bitmap screen, Bitmap template, boolean bottomLeft) {
        if (screen == null || template == null || template.getWidth() < 20
                || template.getHeight() < 20) return null;
        float ratio = Math.min(1f, 600f / screen.getWidth());
        int fw = Math.round(screen.getWidth() * ratio);
        int fh = Math.round(screen.getHeight() * ratio);
        int tw = Math.round(template.getWidth() * ratio);
        int th = Math.round(template.getHeight() * ratio);
        if (tw < 8 || th < 8 || tw > fw || th > fh) return null;
        Bitmap reducedFrame = Bitmap.createScaledBitmap(screen, fw, fh, true);
        Bitmap reducedTemplate = Bitmap.createScaledBitmap(template, tw, th, true);
        try {
            int[] f = new int[fw * fh];
            int[] t = new int[tw * th];
            reducedFrame.getPixels(f, 0, fw, 0, 0, fw, fh);
            reducedTemplate.getPixels(t, 0, tw, 0, 0, tw, th);
            PixelMatcher.Match best = bottomLeft
                    ? IlluminationMatcher.findBottomLeftButton(f, fw, fh, t, tw, th)
                    : PixelMatcher.find(f, fw, fh, t, tw, th);
            if (best == null) return null;
            int x = Math.round((best.left + tw / 2f) / ratio);
            int y = Math.round((best.top + th / 2f) / ratio);
            return new Result(x, y, best.score);
        } finally {
            if (reducedFrame != screen) reducedFrame.recycle();
            if (reducedTemplate != template) reducedTemplate.recycle();
        }
    }
}
