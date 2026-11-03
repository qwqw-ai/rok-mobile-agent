import com.rok.mobileagent.vision.BuildingTitleEvidence;

public final class BuildingTitleEvidenceTest {
    private static BuildingTitleEvidence.Reading r(float score,boolean explicit, boolean top) {
        return new BuildingTitleEvidence.Reading(score,explicit,top);
    }
    private static void eq(int expected,int actual,String name) {
        if(actual!=expected)throw new AssertionError(name+" expected "+expected+" but got "+actual);
    }
    public static void main(String[] args) {
        eq(1,BuildingTitleEvidence.winner(r(.992f,true,true),r(.901f,true,true)),"explicit townhall");
        eq(2,BuildingTitleEvidence.winner(r(.878f,true,true),r(.981f,true,true)),"explicit tavern");
        eq(1,BuildingTitleEvidence.winner(r(.981f,false,true),r(.914f,false,true)),"derived unique heading");
        eq(0,BuildingTitleEvidence.winner(r(.980f,false,true),r(.972f,false,true)),"ambiguous same frame");
        eq(0,BuildingTitleEvidence.winner(r(.974f,true,false),r(.951f,true,false)),"matches outside header");
        eq(0,BuildingTitleEvidence.winner(r(.940f,true,true),r(.949f,true,true)),"low confidence");
        eq(0,BuildingTitleEvidence.winner(r(Float.NaN,true,true),null),"no candidate");
        eq(2,BuildingTitleEvidence.winner(null,r(.978f,true,true)),"only second");
        System.out.println("BuildingTitleEvidence: 8 cases passed");
    }
}
