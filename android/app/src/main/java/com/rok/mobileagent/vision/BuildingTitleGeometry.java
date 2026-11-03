package com.rok.mobileagent.vision;

/**
 * Normalized regions for local image matching, inspired by the use of explicit
 * search regions in user-supplied reference APK. No third-party bitmaps or
 * proprietary source code are embedded here.
 *
 * All coordinates are image pixels (left, top, width, height).
 */
public final class BuildingTitleGeometry {
    private BuildingTitleGeometry() {}

    public static final class Region {
        public final int left, top, width, height;
        Region(int left, int top, int width, int height) {
            this.left=left;this.top=top;this.width=width;this.height=height;
        }
        public boolean contains(int x, int y) {
            return x>=left && x<left+width && y>=top && y<top+height;
        }
    }

    /**
     * The header of a centered game building popup. Deliberately excludes
     * blue body, buttons, numbers and background, unlike full-screen searches.
     */
    public static Region screenHeader(int screenW, int screenH) {
        if (screenW<200 || screenH<180) return null;
        int left=Math.round(screenW*.19f);
        int right=Math.round(screenW*.85f);
        int top=Math.round(screenH*.035f);
        int bottom=Math.round(screenH*.24f);
        if(right-left<45 || bottom-top<25)return null;
        return new Region(left,top,right-left,bottom-top);
    }

    /**
     * For full-window training samples, only the distinguishing *first word*
     * of a title is inspected. The rest ("улучшить до ур. ...") is shared by
     * many buildings and was causing false ties in versions 0.2.0/0.2.1.
     */
    public static Region uniqueNameFromFullWindow(int sampleW, int sampleH,
                                                   int screenW, int screenH) {
        if(sampleW<220 || sampleH<180 || sampleW>=screenW*.90f)return null;
        int left=Math.round(sampleW*.28f);
        int right=Math.round(sampleW*.44f);
        int top=Math.round(sampleH*.025f);
        int bottom=Math.round(sampleH*.080f);
        if(right-left<45 || bottom-top<20)return null;
        return new Region(left,top,right-left,bottom-top);
    }

    public static boolean isNarrowTitle(int w,int h,int screenHeight) {
        return w>=105 && h>=20 && h<=screenHeight*.20f
                && w/(float)h>=3f;
    }
}
