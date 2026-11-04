import com.rok.mobileagent.vision.SceneQualityGate;

public final class SceneQualityGateTest {
    private static void yes(boolean result,String reason){
        if(!result)throw new AssertionError(reason);
    }
    private static SceneQualityGate.Verdict check(boolean scene,int raw,int inliers,
                   double error,double spreadX,double spreadY,double zoom) {
        return SceneQualityGate.check(scene,raw,inliers,error,spreadX,spreadY,zoom);
    }
    public static void main(String[] args) {
        yes(check(true,139,131,1.1,.48,.53,1.0).accepted,"day/night scene");
        yes(check(true,491,472,1.2,.63,.60,1.14).accepted,"moved and zoomed");
        yes(!check(true,4,4,.2,.8,.8,1.).accepted,"insufficient ORB-like evidence");
        yes(!check(true,60,12,.5,.7,.7,1.).accepted,"low inlier ratio");
        yes(!check(true,40,34,.3,.03,.7,1.).accepted,"clustered X");
        yes(!check(true,40,34,.3,.7,.03,1.).accepted,"clustered Y");
        yes(!check(true,40,34,6.,.7,.7,1.).accepted,"bad reprojection");
        yes(!check(true,40,34,1.,.7,.7,3.0).accepted,"unsupported zoom");
        yes(check(false,25,20,.8,.52,.51,1.0).accepted,"verified crop");
        yes(!check(false,25,13,.8,.52,.51,1.0).accepted,"ambiguous crop");
        yes(!check(false,25,20,.8,.52,.51,.60).accepted,"crop scale");
        yes(!check(true,40,35,Double.NaN,.7,.7,1.).accepted,"non-finite");
        yes(check(true,40,35,1.5,.7,.7,1.).confidence>=.953f,
            "accepted geometric scores compatible with temporal gate");
        System.out.println("SceneQualityGate: 13 cases passed");
    }
}
