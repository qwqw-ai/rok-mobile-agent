import com.rok.mobileagent.decision.TargetLockGate;

public class TargetLockGateTest {
    private static TargetLockGate.Reading r(float x,float y,float q,int n,
                                            boolean scene,long at) {
        return new TargetLockGate.Reading(x,y,q,n,scene,at);
    }
    private static void check(boolean expected,TargetLockGate.Reading a,
                              TargetLockGate.Reading b,boolean game) {
        boolean actual=TargetLockGate.mayTap(a,b,game).allowed;
        if(actual!=expected)throw new AssertionError("expected "+expected+" actual "+actual);
    }
    public static void main(String[] args) {
        TargetLockGate.Reading a=r(.52f,.48f,.977f,55,true,1000);
        TargetLockGate.Reading b=r(.53f,.48f,.975f,45,true,1850);
        check(true,a,b,true);
        check(false,a,b,false);
        check(false,a,null,true);
        check(false,a,r(.63f,.48f,.99f,75,true,1850),true);
        check(false,a,r(.53f,.48f,.975f,45,false,1850),true);
        check(false,a,r(.53f,.48f,.975f,11,true,1850),true);
        check(false,a,r(.53f,.48f,.975f,45,true,1000),true);
        check(false,a,r(.53f,.48f,.975f,45,true,6700),true);
        check(false,a,r(.08f,.48f,.975f,45,true,1850),true);
        check(false,a,r(Float.NaN,.48f,.975f,45,true,1850),true);
        System.out.println("TargetLockGateTest passed");
    }
}
