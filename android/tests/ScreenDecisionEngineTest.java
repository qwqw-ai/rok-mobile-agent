import com.rok.mobileagent.vision.ScreenDecisionEngine;
import com.rok.mobileagent.vision.ScreenDecisionEngine.Kind;

public final class ScreenDecisionEngineTest {
    private static void eq(Kind expected, ScreenDecisionEngine.Decision actual, String name) {
        if (actual.kind != expected) throw new AssertionError(name + ": " + actual.kind);
    }
    public static void main(String[] args) {
        // Captured real device scores: building 0.982, dialog 0.941, TownHall 0.976.
        ScreenDecisionEngine.Decision townhall =
                ScreenDecisionEngine.resolve(-1,-1,true,true,.796f,.982f,.941f,
                        "townhall",.976f,.63f);
        eq(Kind.BUILDING,townhall,"TownHall regression");
        if (!townhall.label.contains("РАТУША")) throw new AssertionError("TownHall label missing");
        eq(Kind.BUILDING, ScreenDecisionEngine.resolve(-1,-1,true,true,.80f,.94f,.88f,
                "Tavern",.979f,.55f), "Tavern");
        eq(Kind.DIALOG, ScreenDecisionEngine.resolve(-1,-1,true,true,.80f,.88f,.97f,
                "TownHall",.955f,.60f), "conflicting dialog should block named building");
        eq(Kind.CITY, ScreenDecisionEngine.resolve(.99f,-1,true,true,-1,-1,-1,
                null,-1,-1),"city");
        eq(Kind.MAP, ScreenDecisionEngine.resolve(-1,.974f,true,true,-1,-1,-1,
                null,-1,-1),"map");
        eq(Kind.PROFILE,ScreenDecisionEngine.resolve(-1,-1,true,true,.979f,-1,-1,
                null,-1,-1),"profile");
        eq(Kind.UNKNOWN,ScreenDecisionEngine.resolve(-1,-1,true,true,-1,-1,-1,
                null,-1,-1),"unknown");
        eq(Kind.UNKNOWN,ScreenDecisionEngine.resolve(-1,-1,true,true,.93f,.92f,.91f,
                null,-1,-1),"ambiguous popup");
        // Field report from v0.2.0: TownHall .976 vs second building .969.
        // Without unique title evidence this MUST remain unnamed.
        ScreenDecisionEngine.Decision ambiguous =
            ScreenDecisionEngine.resolve(-1,-1,true,true,.797f,.984f,.890f,
                    "townhall",.976f,.969f,false,"tavern");
        eq(Kind.BUILDING,ambiguous,"ambiguous generic building");
        if (ambiguous.label.contains("РАТУША")) throw new AssertionError("Guessed TownHall");
        if (!ambiguous.reason.contains("tavern") || !ambiguous.reason.contains("id_townhall"))
            throw new AssertionError("Missing competing candidate diagnosis");
        // Strong independent title evidence permits identification even with close base scores.
        ScreenDecisionEngine.Decision resolved =
            ScreenDecisionEngine.resolve(-1,-1,true,true,.797f,.984f,.890f,
                    "townhall",.976f,.969f,true,"tavern");
        eq(Kind.BUILDING,resolved,"confirmed TownHall");
        if (!resolved.label.contains("РАТУША"))throw new AssertionError("Header was ignored");
        // Two full menu images nearly identical; independent title must win.
        ScreenDecisionEngine.Decision separated=
            ScreenDecisionEngine.resolve(-1,-1,true,true,.80f,.985f,.971f,
                    "townhall",.978f,.976f,true,"tavern");
        eq(Kind.BUILDING,separated,"trained title wins over common dialog and other window");
        if (!separated.label.contains("РАТУША"))throw new AssertionError("title rejected");
        ScreenDecisionEngine.Decision unverified=
            ScreenDecisionEngine.resolve(-1,-1,true,true,.80f,.985f,.971f,
                    "townhall",.978f,.976f,false,"tavern");
        if(unverified.label.contains("РАТУША"))throw new AssertionError("guessed without title");
        ScreenDecisionEngine.Decision profileWins=
            ScreenDecisionEngine.resolve(-1,-1,true,true,.99f,.83f,.96f,
                    "townhall",.978f,.976f,true,"tavern");
        if(profileWins.label.contains("РАТУША"))throw new AssertionError("title hid profile");
        System.out.println("ScreenDecisionEngine: 13 cases passed");
    }
}
