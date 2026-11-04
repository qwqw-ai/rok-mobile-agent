package com.rok.mobileagent;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Up to four user-labelled camera viewpoints per building, all stored privately.
 * No inference is performed by this store and no screenshots leave the phone.
 * The old v0.3 primary scene and its marker metadata stay backward-compatible.
 */
public final class SceneVariantStore {
    private static final int HISTORY_SLOTS=3;
    private static final String NEXT="scene_variant_next_";
    private static final String META="scene_variant_meta_";
    private SceneVariantStore(){}

    public static final class View {
        public final File file;
        public final int anchorX,anchorY,width,height;
        View(File file,int anchorX,int anchorY,int width,int height){
            this.file=file;this.anchorX=anchorX;this.anchorY=anchorY;
            this.width=width;this.height=height;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("agent",Context.MODE_PRIVATE);
    }

    private static File slotFile(Context ctx,String id,int slot) {
        File parent=BuildingMarkerStore.sceneFile(ctx,id).getParentFile();
        return new File(parent,"scene_"+id+"_view"+slot+".png");
    }

    /**
     * Archive the existing reference BEFORE overwriting the primary scene.
     * Called when the user manually re-marks the same labelled building from
     * another camera position. Fails rather than silently discarding a sample.
     */
    public static void archiveBeforeReplace(Context ctx,String id) throws IOException {
        BuildingMarkerStore.Marker old=BuildingMarkerStore.get(ctx,id);
        File primary=BuildingMarkerStore.sceneFile(ctx,id);
        if(old==null || !primary.isFile())return;
        SharedPreferences p=prefs(ctx);
        int slot=Math.max(1,Math.min(HISTORY_SLOTS,p.getInt(NEXT+id,1)));
        File dest=slotFile(ctx,id,slot);
        File temp=new File(dest.getParentFile(),dest.getName()+".tmp");
        Files.copy(primary.toPath(),temp.toPath(),StandardCopyOption.REPLACE_EXISTING);
        try {
            Files.move(temp.toPath(),dest.toPath(),StandardCopyOption.REPLACE_EXISTING);
        } finally {
            if(temp.exists())temp.delete();
        }
        String value=String.format(Locale.US,"%.8f,%.8f,%d,%d",
                old.x,old.y,old.screenWidth,old.screenHeight);
        p.edit().putString(META+id+"_"+slot,value)
                .putInt(NEXT+id,slot%HISTORY_SLOTS+1).apply();
    }

    public static List<View> views(Context ctx,String id) {
        List<View> result=new ArrayList<>();
        BuildingMarkerStore.Marker current=BuildingMarkerStore.get(ctx,id);
        if(current==null)return result;
        File primary=BuildingMarkerStore.sceneFile(ctx,id);
        if(primary.isFile())result.add(new View(primary,
                MarkerGeometry.denormalized(current.x,current.screenWidth),
                MarkerGeometry.denormalized(current.y,current.screenHeight),
                current.screenWidth,current.screenHeight));
        SharedPreferences p=prefs(ctx);
        for(int slot=1;slot<=HISTORY_SLOTS;slot++) {
            File file=slotFile(ctx,id,slot);
            if(!file.isFile())continue;
            String raw=p.getString(META+id+"_"+slot,null);
            if(raw==null)continue;
            try {
                String[] parts=raw.split(",");
                if(parts.length!=4)continue;
                float x=Float.parseFloat(parts[0]),y=Float.parseFloat(parts[1]);
                int w=Integer.parseInt(parts[2]),h=Integer.parseInt(parts[3]);
                if(!Float.isFinite(x)||!Float.isFinite(y)||
                        x<0||x>1||y<0||y>1||w<100||h<100)continue;
                result.add(new View(file,
                        MarkerGeometry.denormalized(x,w),MarkerGeometry.denormalized(y,h),w,h));
            } catch(RuntimeException ignored){}
        }
        return result;
    }

    static boolean clear(Context ctx,String id) {
        SharedPreferences.Editor e=prefs(ctx).edit().remove(NEXT+id);
        boolean ok=true;
        for(int slot=1;slot<=HISTORY_SLOTS;slot++) {
            File file=slotFile(ctx,id,slot);
            if(file.exists()&&!file.delete())ok=false;
            e.remove(META+id+"_"+slot);
        }
        if(ok)e.apply();
        return ok;
    }
}
