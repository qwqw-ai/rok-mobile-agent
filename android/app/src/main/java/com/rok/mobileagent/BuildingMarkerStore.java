package com.rok.mobileagent;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Per-building marker metadata; anchor pictures remain app-private PNG files. */
public final class BuildingMarkerStore {
    private static final String PREFIX="building_marker_";
    public static final class Marker {
        public final String id;
        public final float x, y;
        public final int screenWidth, screenHeight;
        public final long screenshotMtime;
        Marker(String id,float x,float y,int screenWidth,int screenHeight,long screenshotMtime) {
            this.id=id;this.x=x;this.y=y;
            this.screenWidth=screenWidth;this.screenHeight=screenHeight;
            this.screenshotMtime=screenshotMtime;
        }
    }
    private BuildingMarkerStore() {}
    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("agent",Context.MODE_PRIVATE);
    }
    public static File imageFile(Context ctx,String id) {
        if(BuildingCatalog.get(id)==null) throw new IllegalArgumentException("Unknown building");
        return new File(new File(ctx.getFilesDir(),"templates"),"marker_"+id+".png");
    }
    /** Permanent context snapshot for independent visual recognition; never overwritten by latest.png. */
    public static File sceneFile(Context ctx,String id) {
        if(BuildingCatalog.get(id)==null) throw new IllegalArgumentException("Unknown building");
        return new File(new File(ctx.getFilesDir(),"templates"),"scene_"+id+".png");
    }
    public static void save(Context ctx,String id,int px,int py,int width,int height,long screenshotMtime) {
        if(BuildingCatalog.get(id)==null || width<1 || height<1
                || px<0 || px>=width || py<0 || py>=height)
            throw new IllegalArgumentException("Invalid marker");
        String value=String.format(Locale.US,"%.6f,%.6f,%d,%d,%d",
                MarkerGeometry.normalized(px,width),
                MarkerGeometry.normalized(py,height),width,height,screenshotMtime);
        prefs(ctx).edit().putString(PREFIX+id,value).apply();
    }
    public static Marker get(Context ctx,String id) {
        if(BuildingCatalog.get(id)==null || !imageFile(ctx,id).isFile()) return null;
        String raw=prefs(ctx).getString(PREFIX+id,null);
        if(raw==null) return null;
        try {
            String[] parts=raw.split(",");
            if(parts.length!=5) return null;
            float x=Float.parseFloat(parts[0]),y=Float.parseFloat(parts[1]);
            int w=Integer.parseInt(parts[2]),h=Integer.parseInt(parts[3]);
            long capture=Long.parseLong(parts[4]);
            if(!Float.isFinite(x)||!Float.isFinite(y)||x<0f||y<0f
                    ||x>1f||y>1f||w<100||h<100) return null;
            return new Marker(id,x,y,w,h,capture);
        } catch (RuntimeException invalid) {return null;}
    }
    public static List<Marker> all(Context ctx) {
        List<Marker> found=new ArrayList<>();
        for(BuildingCatalog.Entry e:BuildingCatalog.entries()) {
            Marker m=get(ctx,e.id);
            if(m!=null)found.add(m);
        }
        return found;
    }
    public static boolean delete(Context ctx,String id) {
        if(BuildingCatalog.get(id)==null)return false;
        File image=imageFile(ctx,id);
        File scene=sceneFile(ctx,id);
        boolean ok=(!image.exists()||image.delete()) && (!scene.exists()||scene.delete());
        if(ok)ok=SceneVariantStore.clear(ctx,id);
        if(ok)prefs(ctx).edit().remove(PREFIX+id).apply();
        return ok;
    }
}
