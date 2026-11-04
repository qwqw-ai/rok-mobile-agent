import com.rok.mobileagent.vision.SceneLighting;
public final class SceneLightingTest {
    private static void yes(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    private static int[] screen(int y){int[] f=new int[300*200];int p=0xff000000|(y<<16)|(y<<8)|y;java.util.Arrays.fill(f,p);return f;}
    public static void main(String[] args){
        yes(SceneLighting.classify(screen(165),300,200)==SceneLighting.Phase.DAY,"day");
        yes(SceneLighting.classify(screen(80),300,200)==SceneLighting.Phase.NIGHT,"night");
        yes(SceneLighting.classify(screen(118),300,200)==SceneLighting.Phase.TRANSITION,"dusk");
        yes(SceneLighting.classify(null,300,200)==SceneLighting.Phase.UNKNOWN,"null");
        System.out.println("SceneLighting: 4 cases passed");
    }
}
