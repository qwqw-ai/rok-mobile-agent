package com.rok.mobileagent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Independent temporal safety gate for user-tagged building markers.
 * Matching one screenshot is NOT enough: a marker needs two consistent
 * consecutive reads and cannot be inherited from its previous position.
 */
public final class MarkerTrackingGate {
    public static final class Candidate {
        public final String id;
        public final float x, y, score;
        public Candidate(String id,float x,float y,float score) {
            this.id=id; this.x=x; this.y=y; this.score=score;
        }
    }
    private final Map<String,Candidate> previous=new HashMap<>();
    public void reset() {previous.clear();}

    public List<Candidate> accept(List<Candidate> fresh) {
        List<Candidate> confirmed=new ArrayList<>();
        Map<String,Candidate> next=new HashMap<>();
        if(fresh==null) {reset();return confirmed;}
        for(Candidate item:fresh) {
            if(item==null || item.id==null || !Float.isFinite(item.score)
                    || item.score<.953f || !Float.isFinite(item.x)
                    || !Float.isFinite(item.y) || item.x<0f || item.y<0f
                    || item.x>1f || item.y>1f) continue;
            boolean collision=false;
            for(Candidate rival:fresh) {
                if(rival==null || rival==item || rival.id==null
                        || rival.id.equals(item.id) || !Float.isFinite(rival.score))continue;
                if(Math.abs(rival.x-item.x)<.05f && Math.abs(rival.y-item.y)<.09f
                        && item.score-rival.score<.028f) {collision=true;break;}
            }
            if(collision)continue;
            next.put(item.id,item);
            Candidate prior=previous.get(item.id);
            if(prior!=null && Math.abs(item.x-prior.x)<=.03f
                    && Math.abs(item.y-prior.y)<=.05f) {
                confirmed.add(item);
            }
        }
        previous.clear();
        previous.putAll(next);
        return confirmed;
    }
}
