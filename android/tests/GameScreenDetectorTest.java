import com.rok.mobileagent.GameScreenDetector;
import static com.rok.mobileagent.GameScreenDetector.Screen;

public class GameScreenDetectorTest {
    private static void check(Screen expected, float map, float city,
                              boolean savedMap, boolean savedCity, String reason) {
        Screen actual = GameScreenDetector.classify(map, city, savedMap, savedCity);
        if (actual != expected) throw new AssertionError(
                reason + ": expected=" + expected + " actual=" + actual);
    }
    public static void main(String[] args) {
        check(Screen.CITY, .96f, .48f, true, true, "city");
        check(Screen.MAP, .40f, .97f, true, true, "world map");
        check(Screen.UNKNOWN, .85f, .62f, true, true, "missing both icons");
        check(Screen.UNKNOWN, .92f, .95f, true, true, "both icons present");
        check(Screen.UNKNOWN, .92f, .895f, true, true, "scores too close");
        check(Screen.UNKNOWN, .99f, .20f, false, true, "missing map template");
        check(Screen.UNKNOWN, .20f, .99f, true, false, "missing city template");
        check(Screen.UNKNOWN, Float.NaN, .98f, true, true, "invalid score");
        System.out.println("GameScreenDetector: 8 tests passed.");
    }
}
