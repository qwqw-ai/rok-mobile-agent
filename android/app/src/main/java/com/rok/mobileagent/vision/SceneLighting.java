package com.rok.mobileagent.vision;

import java.util.Arrays;

/** Separate, conservative scene-lighting evidence. Never used as building ID. */
public final class SceneLighting {
    public enum Phase { DAY, NIGHT, TRANSITION, UNKNOWN }
    private SceneLighting(){}
    public static Phase classify(int[] argb, int w, int h) {
        if(argb==null||w<100||h<100||argb.length<(long)w*h)return Phase.UNKNOWN;
        int[] values=new int[1024];
        int n=0;
        // Sample only the playable center; exclude most toolbars and status badges.
        for(int y=h/5;y<h*4/5;y+=Math.max(1,h/27)) {
            for(int x=w/5;x<w*4/5;x+=Math.max(1,w/27)) {
                int p=argb[y*w+x];
                int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;
                if(n==values.length)break;
                values[n++]=(77*r+150*g+29*b)>>>8;
            }
        }
        if(n<100)return Phase.UNKNOWN;
        Arrays.sort(values,0,n);
        int median=values[n/2];
        if(median<=100)return Phase.NIGHT;
        if(median>=140)return Phase.DAY;
        return Phase.TRANSITION;
    }
}
