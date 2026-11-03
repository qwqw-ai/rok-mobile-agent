import com.rok.mobileagent.NamedBuilding;

public final class NamedBuildingTest {
    private static void require(boolean b, String what) {
        if (!b) throw new AssertionError(what);
    }
    public static void main(String[] args) {
        require(NamedBuilding.isBuildingName("Tavern"), "legacy Tavern should be searched");
        require(NamedBuilding.isBuildingName("building_tavern"), "prefixed Tavern");
        require(NamedBuilding.isBuildingName("building_townhall"), "Town Hall template");
        require(NamedBuilding.isBuildingName("Farm"), "farm alias");
        require(NamedBuilding.isBuildingName("lumbermill"), "new catalog entries");
        require("ЛЕСОПИЛКА".equals(NamedBuilding.displayName("lumbermill")), "catalog localized");
        require(NamedBuilding.isBuildingName("workshop"), "workshop alias");
        require(NamedBuilding.isBuildingName("range"), "range alias");
        require(NamedBuilding.isBuildingName("camp"), "camp alias");
        require("МАСТЕРСКАЯ".equals(NamedBuilding.displayName("workshop")), "workshop display");
        require("СТРЕЛЬБИЩЕ".equals(NamedBuilding.displayName("range")), "range display");
        require("ЛАГЕРЬ".equals(NamedBuilding.displayName("camp")), "camp display");
        require(!NamedBuilding.isBuildingName("map"), "navigation is not a building");
        require(!NamedBuilding.isBuildingName("confirm"), "arbitrary button excluded");
        require(!NamedBuilding.isBuildingName("building_"), "empty building name excluded");
        require("ТАВЕРНА".equals(NamedBuilding.displayName("Tavern")), "Tavern localized");
        require("РАТУША".equals(NamedBuilding.displayName("building_townhall")), "Town Hall localized");
        require(NamedBuilding.confident(.98f, .70f, .81f, .62f), "strong match");
        require(!NamedBuilding.confident(.93f, .50f, .60f, .50f), "low score rejected");
        require(!NamedBuilding.confident(.970f, .950f, .60f, .50f), "ambiguous buildings rejected");
        require(!NamedBuilding.confident(.970f, .50f, .950f, .50f), "profile conflict rejected");
        require(!NamedBuilding.confident(.970f, .50f, .50f, .952f), "dialog conflict rejected");
        require(!NamedBuilding.confident(Float.NaN, .50f, .50f, .50f), "NaN rejected");
        System.out.println("NamedBuilding: 23 tests passed");
    }
}
