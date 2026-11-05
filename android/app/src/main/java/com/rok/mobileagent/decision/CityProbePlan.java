package com.rok.mobileagent.decision;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Port of the bounded grid-probe idea in yuceltoluyag/Rise-of-Kingdoms-Bot.
 * Device-independent, 20 central city probes; no camera swipes and no
 * assumption that a tap identifies the building. Identity comes from menu OCR.
 */
public final class CityProbePlan {
    public static final class Point {
        public final float x,y;
        public final int index,total;
        Point(float x,float y,int index,int total){
            this.x=x;this.y=y;this.index=index;this.total=total;
        }
    }
    private static final class Cell {
        final float x,y;
        Cell(float x,float y){this.x=x;this.y=y;}
    }
    private final List<Cell> grid=new ArrayList<>();
    private final Set<Integer> visited=new HashSet<>();
    private int cursor;

    public CityProbePlan() {
        float[] xs={.22f,.34f,.46f,.58f,.70f};
        float[] ys={.27f,.40f,.53f,.66f};
        for(float y:ys)for(float x:xs)grid.add(new Cell(x,y));
        // Find the dense city center before scanning farther towards UI edges.
        grid.sort(Comparator.comparingDouble(c ->
            Math.pow(c.x-.46f,2)+Math.pow((c.y-.49f)*1.25f,2)));
    }

    public int total(){return grid.size();}
    public int checked(){return cursor;}

    /**
     * Skip points within a confirmed object's footprint. These are candidate
     * sites, NOT authoritative building positions.
     */
    public Point next() {
        if(cursor>=grid.size())return null;
        Cell c=grid.get(cursor);
        return new Point(c.x,c.y,++cursor,grid.size());
    }
}
