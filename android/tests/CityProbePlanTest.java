import com.rok.mobileagent.decision.CityProbePlan;
import java.util.HashSet;

public final class CityProbePlanTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args){
        CityProbePlan p=new CityProbePlan();
        check(p.total()==20,"20 bounded candidate taps");
        check(p.checked()==0,"initially empty");
        HashSet<String> unique=new HashSet<>();
        int count=0;
        CityProbePlan.Point point;
        while((point=p.next())!=null) {
            count++;
            check(point.x>=.20f&&point.x<=.75f,"never reach side toolbar");
            check(point.y>=.25f&&point.y<=.70f,"never reach HUD/bottom bar");
            check(point.index==count && point.total==20,"progress correct");
            check(unique.add(point.x+":"+point.y),"duplicate tap");
        }
        check(count==20 && p.checked()==20 && p.next()==null,"bounded search stops");
        System.out.println("CityProbePlan: 20 positions, safe bounds, progress and stop OK");
    }
}
