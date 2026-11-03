import com.rok.mobileagent.MenuScreenDetector;
import static com.rok.mobileagent.MenuScreenDetector.Screen;

public final class MenuScreenDetectorTest {
    private static void check(Screen expect, float profile, float building, float dialog, String name) {
        Screen actual = MenuScreenDetector.classify(profile, building, dialog);
        if (actual != expect) {
            throw new AssertionError(name + ": expected " + expect + ", got " + actual);
        }
    }
    public static void main(String[] args) {
        check(Screen.PROFILE, .987f, .50f, .40f, "profile");
        check(Screen.BUILDING, .43f, .963f, .65f, "building");
        check(Screen.DIALOG, .23f, .61f, .980f, "dialog");
        check(Screen.NONE, -1f, -1f, -1f, "no trained menus");
        check(Screen.NONE, .52f, .68f, .71f, "no detected popup");
        check(Screen.UNCERTAIN, .932f, .53f, .60f, "borderline popup");
        check(Screen.UNCERTAIN, .959f, .94f, .42f, "ambiguous popups");
        check(Screen.PROFILE, .964f, Float.NaN, -.10f, "invalid missing score");
        check(Screen.NONE, Float.NaN, Float.NaN, -1f, "no valid scores");
        System.out.println("MenuScreenDetector: 9 tests passed");
    }
}
