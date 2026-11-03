package com.rok.mobileagent;

/** Geometry of a user-placed visual marker and its small image anchor. */
public final class MarkerGeometry {
    private MarkerGeometry() {}
    public static final class Box {
        public final int left, top, width, height;
        public Box(int left, int top, int width, int height) {
            this.left=left;this.top=top;this.width=width;this.height=height;
        }
    }
    public static Box anchorCrop(int screenW,int screenH,int centerX,int centerY) {
        if(screenW<160 || screenH<120 || centerX<0 || centerY<0
                || centerX>=screenW || centerY>=screenH) return null;
        int w=Math.min(screenW,Math.max(100,Math.round(screenW*.13f)));
        int h=Math.min(screenH,Math.max(80,Math.round(screenH*.21f)));
        int left=Math.max(0,Math.min(screenW-w,centerX-w/2));
        int top=Math.max(0,Math.min(screenH-h,centerY-h/2));
        return new Box(left,top,w,h);
    }
    public static float normalized(int pixel,int size) {
        return size<=1 ? 0f : Math.max(0f,Math.min(1f,pixel/(float)(size-1)));
    }
    public static int denormalized(float relative,int size) {
        return size<=1 ? 0 : Math.max(0,Math.min(size-1,
                Math.round(relative*(size-1))));
    }

    /** A marker is never trusted unless the stored picture matches a fresh screen. */
    public static boolean confident(float score,float closestCompetitor) {
        return Float.isFinite(score) && score>=.978f
                && (!Float.isFinite(closestCompetitor)
                    || closestCompetitor<0f || score-closestCompetitor>=.028f);
    }
}
