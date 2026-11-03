import com.rok.mobileagent.PixelMatcher;
import java.util.Random;

public final class PixelMatcherTest {
    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        Random rng = new Random(77);
        int w = 230, h = 130, tw = 32, th = 22, px = 71, py = 39;
        int[] frame = new int[w*h];
        for (int i = 0; i < frame.length; i++) frame[i] = 0xff000000 | rng.nextInt(0xffffff);
        int[] crop = new int[tw*th];
        for (int y=0;y<th;y++) System.arraycopy(frame,(py+y)*w+px,crop,y*tw,tw);
        PixelMatcher.Match result = PixelMatcher.find(frame,w,h,crop,tw,th);
        expect(result != null, "should find pattern");
        expect(result.left == px && result.top == py, "wrong match coordinates: " + result.left + "," + result.top);
        expect(result.score > .99f, "expected exact match");
        int[] other = new int[tw*th];
        for (int i=0;i<other.length;i++) other[i] = 0xff000000 | rng.nextInt(0xffffff);
        PixelMatcher.Match noise = PixelMatcher.find(frame,w,h,other,tw,th);
        expect(noise != null && noise.score < .91f, "should reject unrelated patch");
        expect(PixelMatcher.find(frame,w,h,other,2,2) == null, "reject too small");
        expect(PixelMatcher.find(frame,w,h,other,w+1,th) == null, "reject too large");
        System.out.println("PixelMatcher: 5 checks passed");
    }
}
