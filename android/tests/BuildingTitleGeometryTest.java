import com.rok.mobileagent.vision.BuildingTitleGeometry;

public final class BuildingTitleGeometryTest {
    private static void check(boolean condition,String name) {
        if(!condition) throw new AssertionError(name);
    }
    public static void main(String[] args) {
        BuildingTitleGeometry.Region roi=BuildingTitleGeometry.screenHeader(1536,709);
        check(roi!=null,"ROI available");
        check(roi.contains(750,90),"actual screenshot game title within ROI");
        check(!roi.contains(900,300),"game body outside ROI");
        check(!roi.contains(100,80),"game left HUD excluded");
        BuildingTitleGeometry.Region name =
            BuildingTitleGeometry.uniqueNameFromFullWindow(962,600,1536,709);
        check(name!=null,"full menu crop available");
        check(name.left==269 && name.width==154,"crop first word, not whole heading");
        check(name.top==15 && name.height==33,"crop title line only");
        check(BuildingTitleGeometry.uniqueNameFromFullWindow(120,40,1536,709)==null,
                "already narrow title not re-cropped");
        check(BuildingTitleGeometry.uniqueNameFromFullWindow(1800,900,1536,709)==null,
                "do not confuse full screen with popup");
        check(BuildingTitleGeometry.isNarrowTitle(160,36,709),"narrow title supported");
        check(!BuildingTitleGeometry.isNarrowTitle(100,100,709),"square icon not title");
        System.out.println("BuildingTitleGeometry: 10 cases passed");
    }
}
