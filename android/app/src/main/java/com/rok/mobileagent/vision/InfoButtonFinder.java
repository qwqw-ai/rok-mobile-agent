package com.rok.mobileagent.vision;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import java.io.InputStream;
import org.opencv.android.Utils;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.imgproc.Imgproc;

/**
 * Searches for the RoK "building info" action icon near a selected object.
 * Icon references are from an MIT-licensed open RoK bot. A detected icon is
 * merely an action candidate; a building is ONLY confirmed by subsequent OCR.
 */
public final class InfoButtonFinder {
    private final Context context;
    public static final class Hit {
        public final int x,y;
        public final double score;
        Hit(int x,int y,double score){this.x=x;this.y=y;this.score=score;}
    }
    public InfoButtonFinder(Context context){
        this.context=context.getApplicationContext();
    }

    public Hit find(Bitmap screen,int tapX,int tapY) {
        if(screen==null||screen.isRecycled()||!BuildingVisionEngine.available())
            return null;
        int w=screen.getWidth(),h=screen.getHeight();
        int left=Math.max((int)(w*.15),tapX-(int)(w*.24));
        int right=Math.min((int)(w*.86),tapX+(int)(w*.24));
        int top=Math.max((int)(h*.17),tapY-(int)(h*.34));
        int bottom=Math.min((int)(h*.83),tapY+(int)(h*.32));
        if(right-left<50||bottom-top<50)return null;
        Mat full=new Mat(),gray=new Mat();
        try {
            Utils.bitmapToMat(screen,full);
            Imgproc.cvtColor(full,gray,Imgproc.COLOR_RGBA2GRAY);
            Mat roi=gray.submat(new Rect(left,top,right-left,bottom-top));
            try {
                Hit best=null;
                for(String asset:new String[]{"building_info_button.png",
                                              "building_info_button_2.png"}) {
                    Mat base=readReference(asset);
                    if(base==null)continue;
                    try {
                        for(double scale:new double[]{.85,1.0,1.20,1.45}) {
                            int tw=Math.max(8,(int)Math.round(base.cols()*scale));
                            int th=Math.max(8,(int)Math.round(base.rows()*scale));
                            if(tw>=roi.cols()||th>=roi.rows())continue;
                            Mat template=new Mat(),score=new Mat();
                            try {
                                Imgproc.resize(base,template,new org.opencv.core.Size(tw,th));
                                Imgproc.matchTemplate(roi,template,score,
                                        Imgproc.TM_CCOEFF_NORMED);
                                Core.MinMaxLocResult loc=Core.minMaxLoc(score);
                                if(Double.isFinite(loc.maxVal)&&loc.maxVal>=.84 &&
                                   (best==null||loc.maxVal>best.score)) {
                                    best=new Hit(left+(int)Math.round(loc.maxLoc.x+tw*.5),
                                                 top+(int)Math.round(loc.maxLoc.y+th*.5),
                                                 loc.maxVal);
                                }
                            } finally {template.release();score.release();}
                        }
                    } finally {base.release();}
                }
                return best;
            } finally {roi.release();}
        } catch(Exception error){
            Log.w("RoKExplorer","Cannot recognize info action",error);
            return null;
        } finally {full.release();gray.release();}
    }

    private Mat readReference(String asset) {
        Bitmap bitmap=null;
        try(InputStream stream=context.getAssets().open("legacy_rok/"+asset)) {
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inScaled=false;
            bitmap=BitmapFactory.decodeStream(stream,null,opts);
            if(bitmap==null)return null;
            Mat rgba=new Mat(),gray=new Mat();
            try {
                Utils.bitmapToMat(bitmap,rgba);
                Imgproc.cvtColor(rgba,gray,Imgproc.COLOR_RGBA2GRAY);
                return gray;
            } finally {rgba.release();}
        } catch(Exception error){
            Log.w("RoKExplorer","Missing building info icon "+asset,error);
            return null;
        } finally {if(bitmap!=null)bitmap.recycle();}
    }
}
