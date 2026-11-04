import com.rok.mobileagent.MarkerTrackingGate;
import java.util.Arrays;
import java.util.List;

public final class MarkerTrackingGateTest {
    private static void check(boolean b,String why) {if(!b)throw new AssertionError(why);}
    private static MarkerTrackingGate.Candidate c(String id,float x,float y,float score) {
        return new MarkerTrackingGate.Candidate(id,x,y,score);
    }
    public static void main(String[] args) {
        MarkerTrackingGate g=new MarkerTrackingGate();
        List<MarkerTrackingGate.Candidate> frame=Arrays.asList(c("townhall",.4f,.5f,.995f));
        check(g.accept(frame).isEmpty(),"one frame must not confirm");
        check(g.accept(frame).size()==1,"second consistent frame confirmed");
        check(g.accept(Arrays.asList(c("townhall",.8f,.7f,.996f))).isEmpty(),"moved camera hides old pin");
        check(g.accept(Arrays.asList(c("townhall",.8f,.7f,.996f))).size()==1,"new place can reconfirm");
        check(g.accept(Arrays.asList()).isEmpty(),"disappeared building hidden");
        check(g.accept(frame).isEmpty(),"after disappearance require 2 frames");
        check(g.accept(Arrays.asList(c("townhall",.4f,.5f,.950f))).isEmpty(),"weak match rejected");
        check(g.accept(Arrays.asList(c("townhall",.4f,.5f,.997f),
                c("tavern",.41f,.51f,.994f))).isEmpty(),"conflicting overlapping matches rejected");
        g.reset();
        check(g.accept(frame).isEmpty(),"reset removes confirmation");
        check(g.accept(frame).size()==1,"reconfirmation");
        g.reset();
        List<MarkerTrackingGate.Candidate> near=Arrays.asList(c("townhall",.4f,.5f,.956f));
        check(g.accept(near).isEmpty(),"moderate first frame cannot confirm");
        check(g.accept(near).size()==1,"moderate score needs temporal confirmation");
        System.out.println("MarkerTrackingGate: 12 cases passed");
    }
}
