import com.rok.mobileagent.decision.BuildingNameResolver;

public final class BuildingNameResolverTest {
    private static void eq(String expect,String actual,String message) {
        if(expect==null?actual!=null:!expect.equals(actual))
            throw new AssertionError(message+" expected="+expect+" actual="+actual);
    }
    public static void main(String[] args) {
        eq("townhall",BuildingNameResolver.resolve("Ратуша"),"Russian hall");
        eq("townhall",BuildingNameResolver.resolve("РАТУША 15"),"level at end");
        eq("townhall",BuildingNameResolver.resolve("Ур. 12 Ратуша"),"level at start");
        eq("townhall",BuildingNameResolver.resolve("City Hall Lv. 12"),"English hall");
        eq("tavern",BuildingNameResolver.resolve("Таверна\nОткрыть"),"Russian tavern");
        eq("tavern",BuildingNameResolver.resolve("Tavern Level 5"),"English tavern");
        eq(null,BuildingNameResolver.resolve("Ратуша\nТаверна"),"conflicting identities");
        eq(null,BuildingNameResolver.resolve("Улучшить Ратушу"),"quest is not a title");
        eq(null,BuildingNameResolver.resolve("Таверна доступна"),"sentence not title");
        eq(null,BuildingNameResolver.resolve("Здания"),"unrelated text");
        eq(null,BuildingNameResolver.resolve(null),"null");
        System.out.println("BuildingNameResolver: 11 cases passed");
    }
}
