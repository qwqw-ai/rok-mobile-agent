import com.rok.mobileagent.PixelMatcher;
import com.rok.mobileagent.IlluminationMatcher;
import java.util.Random;

public final class LightingMatcherTest {
    private static int rgb(int r,int g,int b){
        return 0xff000000 | (Math.min(255,Math.max(0,r))<<16)
                | (Math.min(255,Math.max(0,g))<<8) | Math.min(255,Math.max(0,b));
    }
    private static int night(int c){
        return rgb((int)(((c>>16)&255)*.52), (int)(((c>>8)&255)*.68), (int)((c&255)*.83));
    }
    private static void icon(int[] im,int w,int x,int y,int size,boolean wrong){
        for(int yy=0;yy<size;yy++)for(int xx=0;xx<size;xx++){
            int dx=xx-size/2,dy=yy-size/2,d=dx*dx+dy*dy;
            int c=im[(y+yy)*w+x+xx];
            if(d<(size/2-1)*(size/2-1)){
                c=rgb(15,105,203);
                if(d>(size/2-5)*(size/2-5))c=rgb(198,172,71);
                if(wrong?Math.abs(dx-dy)<3||Math.abs(dx+dy)<3:
                        Math.abs(dx)<3||Math.abs(dy)<3||dx==dy)c=rgb(255,245,238);
            }
            im[(y+yy)*w+x+xx]=c;
        }
    }
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    public static void main(String[] args){
        final int w=260,h=150,size=42,x=19,y=97;
        Random rng=new Random(425);
        int[] daylight=new int[w*h];
        for(int i=0;i<daylight.length;i++)
            daylight[i]=rgb(45+rng.nextInt(26),145+rng.nextInt(24),54+rng.nextInt(12));
        icon(daylight,w,x,y,size,false);
        int[] target=new int[size*size];
        for(int row=0;row<size;row++)
            System.arraycopy(daylight,(y+row)*w+x,target,row*size,size);
        PixelMatcher.Match day=IlluminationMatcher.findBottomLeftButton(daylight,w,h,target,size,size);
        check(day!=null&&day.left==x&&day.top==y&&day.score>.91f,"Day icon not found");
        int[] dark=daylight.clone();
        for(int i=0;i<dark.length;i++)dark[i]=night(dark[i]);
        PixelMatcher.Match darkResult=IlluminationMatcher.findBottomLeftButton(dark,w,h,target,size,size);
        check(darkResult!=null&&darkResult.left==x&&darkResult.top==y&&darkResult.score>.91f,
                "Night icon not found");
        int[] other=daylight.clone();
        for(int yy=0;yy<size;yy++)for(int xx=0;xx<size;xx++)
            other[(y+yy)*w+x+xx]=rgb(60,150,62);
        icon(other,w,x,y,size,true);
        PixelMatcher.Match negative=IlluminationMatcher.findBottomLeftButton(other,w,h,target,size,size);
        check(negative==null||negative.score<.91f,"Different icon wrongly accepted");
        System.out.println("LightingMatcherTest: day/night/other passed");
    }
}
