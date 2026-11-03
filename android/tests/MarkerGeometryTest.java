import com.rok.mobileagent.MarkerGeometry;
public final class MarkerGeometryTest {
    private static void check(boolean yes,String message){
        if(!yes)throw new AssertionError(message);
    }
    public static void main(String[] args){
        MarkerGeometry.Box a=MarkerGeometry.anchorCrop(1536,709,700,300);
        check(a!=null,"valid crop");
        check(a.left<=700 && a.left+a.width>700,"contains tap horizontally");
        check(a.top<=300 && a.top+a.height>300,"contains tap vertically");
        MarkerGeometry.Box border=MarkerGeometry.anchorCrop(1536,709,0,0);
        check(border.left==0 && border.top==0,"clamps to screen");
        check(MarkerGeometry.anchorCrop(100,50,20,20)==null,"reject tiny screens");
        check(MarkerGeometry.denormalized(MarkerGeometry.normalized(611,1536),1536)==611,"roundtrip");
        check(MarkerGeometry.confident(.996f,.92f),"strong match");
        check(!MarkerGeometry.confident(.985f,.979f),"ambiguous");
        check(!MarkerGeometry.confident(.951f,-1f),"too low");
        check(!MarkerGeometry.confident(Float.NaN,-1f),"NaN");
        System.out.println("MarkerGeometry: 10 cases passed");
    }
}
