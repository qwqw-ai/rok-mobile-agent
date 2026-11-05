package com.rok.mobileagent.vision;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.rok.mobileagent.decision.BuildingNameResolver;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Offline Russian/English OCR of the central building-title region.
 * Bundled tessdata_fast models are copied from APK assets on first use.
 * A textual identity is reported only for an unambiguous complete title line.
 */
public final class MenuTextOcr {
    public static final class Reading {
        public final String id;
        public final int confidence;
        public final String text;
        Reading(String id,int confidence,String text){
            this.id=id;this.confidence=confidence;this.text=text;
        }
    }

    private final Context context;
    private TessBaseAPI api;
    private boolean initialized;
    private boolean attempted;
    public MenuTextOcr(Context context){this.context=context.getApplicationContext();}

    private synchronized boolean ready() {
        if(attempted)return initialized;
        attempted=true;
        try {
            File dir=new File(context.getFilesDir(),"ocr_data");
            File folder=new File(dir,"tessdata");
            if(!folder.isDirectory()&&!folder.mkdirs())throw new IllegalStateException("OCR directory");
            for(String lang:new String[]{"rus","eng"}) {
                File file=new File(folder,lang+".traineddata");
                if(file.isFile()&&file.length()>1024)continue;
                File tmp=new File(folder,lang+".partial");
                try(InputStream in=context.getAssets().open("tessdata/"+lang+".traineddata");
                    FileOutputStream out=new FileOutputStream(tmp)) {
                    byte[] buf=new byte[16384];int n;
                    while((n=in.read(buf))!=-1)out.write(buf,0,n);
                }
                if(!tmp.renameTo(file))throw new IllegalStateException("OCR data rename");
            }
            api=new TessBaseAPI();
            initialized=api.init(dir.getAbsolutePath(),"rus+eng",TessBaseAPI.OEM_LSTM_ONLY);
            if(initialized)api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
        } catch(Exception e) {
            Log.e("RoKOCR","Cannot initialize local OCR",e);
            initialized=false;
        }
        return initialized;
    }

    /**
     * Targeted OCR, not a giant screenshot crop. On sparse game screens
     * Tesseract PSM_AUTO often misses a single heading; small header ROIs
     * with PSM_SINGLE_BLOCK are dramatically more reliable.
     */
    public synchronized Reading identify(Bitmap frame) {
        return recognize(frame,true);
    }

    /** Faster read when only the selected-building banner should be visible. */
    public synchronized Reading identifyQuick(Bitmap frame) {
        return recognize(frame,false);
    }

    private Reading recognize(Bitmap frame,boolean includeDialogFallback) {
        if(frame==null||frame.isRecycled()||!ready())return null;
        // Ordered from the high-value selected-building title band to
        // broad detailed-information menus. Width/height are fractions.
        final float[][] boxes=includeDialogFallback
            ?new float[][]{
                {.20f,.11f,.80f,.34f},
                {.26f,.12f,.74f,.30f},
                {.18f,.23f,.83f,.55f},
                {.12f,.10f,.89f,.72f}
            }
            :new float[][]{
                {.20f,.11f,.80f,.34f},
                {.26f,.12f,.74f,.30f}
            };
        for(int i=0;i<boxes.length;i++) {
            float[] rect=boxes[i];
            int left=Math.round(frame.getWidth()*rect[0]);
            int top=Math.round(frame.getHeight()*rect[1]);
            int right=Math.round(frame.getWidth()*rect[2]);
            int bottom=Math.round(frame.getHeight()*rect[3]);
            if(right<=left||bottom<=top)continue;
            Bitmap crop=Bitmap.createBitmap(frame,left,top,right-left,bottom-top);
            try {
                api.setPageSegMode(i<2 ? TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                                        : TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
                api.setImage(crop);
                String text=api.getUTF8Text();
                int confidence=api.meanConfidence();
                api.clear();
                String id=BuildingNameResolver.resolve(text);
                if(id!=null&&confidence>=40)
                    return new Reading(id,confidence,text);
            } catch(RuntimeException error) {
                Log.w("RoKOCR","Cannot read header ROI "+i,error);
                try {api.clear();}catch(RuntimeException ignored){}
            } finally {
                crop.recycle();
            }
        }
        return null;
    }

    public synchronized void close() {
        if(api!=null){api.recycle();api=null;}
        attempted=false;initialized=false;
    }
}
