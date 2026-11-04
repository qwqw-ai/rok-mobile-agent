package com.rok.mobileagent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;

/**
 * Verified observations from actual in-game titles. Positions are historical:
 * after camera movement they are NOT permission to tap stale coordinates.
 */
public final class ConfirmedBuildingStore {
    private static final String PREFIX="confirmed_building_";
    private ConfirmedBuildingStore(){}

    public static void record(Context ctx,String id,float x,float y,
                              int width,int height) {
        if(BuildingCatalog.get(id)==null||!Float.isFinite(x)||!Float.isFinite(y)||
           x<0||x>1||y<0||y>1||width<100||height<100)return;
        String value=String.format(Locale.US,"%.5f,%.5f,%d,%d,%d",
                x,y,width,height,System.currentTimeMillis());
        ctx.getSharedPreferences("agent",Context.MODE_PRIVATE).edit()
                .putString(PREFIX+id,value).apply();
    }

    public static String summary(Context ctx,String id) {
        if(BuildingCatalog.get(id)==null)return "неизвестное здание";
        String raw=ctx.getSharedPreferences("agent",Context.MODE_PRIVATE)
                .getString(PREFIX+id,null);
        if(raw==null)return "нет подтверждённого наблюдения";
        try {
            String[] p=raw.split(",");
            if(p.length!=5)return "нет подтверждённого наблюдения";
            long time=Long.parseLong(p[4]);
            if(time<=0)return "нет подтверждённого наблюдения";
            return "название подтверждено OCR; последняя позиция — историческая";
        } catch(RuntimeException e) {
            return "нет подтверждённого наблюдения";
        }
    }
}
