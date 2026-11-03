import com.rok.mobileagent.BuildingCatalog;

public final class BuildingCatalogTest {
    private static void yes(boolean condition, String message) {
        if(!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        BuildingCatalog.Entry[] a=BuildingCatalog.entries();
        yes(a.length>=12,"catalog contains buildings");
        yes("townhall".equals(BuildingCatalog.canonical("cityhall")),"legacy city hall");
        yes("townhall".equals(BuildingCatalog.canonical("building_TownHall")),"legacy template");
        yes("townhall".equals(BuildingCatalog.canonical("id_TownHall")),"title template");
        yes("archeryrange".equals(BuildingCatalog.canonical("range")),"reference range alias");
        yes("id_tavern".equals(BuildingCatalog.get("tavern").titleTemplate()),"stable title name");
        yes("building_tavern".equals(BuildingCatalog.get("tavern").featureTemplate()),"stable feature name");
        yes(BuildingCatalog.canonical("map")==null,"buttons not buildings");
        yes(BuildingCatalog.canonical("unknown_building")==null,"unknown building excluded");
        a[0]=null;
        yes(BuildingCatalog.entries()[0]!=null,"catalog snapshot immutable");
        System.out.println("BuildingCatalog: 10 cases passed");
    }
}
