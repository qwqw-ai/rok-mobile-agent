package com.rok.mobileagent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.rok.mobileagent.vision.BuildingVisionEngine;
import java.io.File;
import java.io.FileOutputStream;
import java.util.Random;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Android runtime smoke test: native OpenCV, full reference scene, feature
 * extraction, homography and translated building location. Uses ONLY synthetic
 * textures, no copyrighted game assets, no accessibility actions or network.
 */
@RunWith(AndroidJUnit4.class)
public final class BuildingVisionEngineSmokeTest {
    private static final int W=960,H=600;
    private static final int ORIGINAL_X=505,ORIGINAL_Y=310;

    private static Bitmap scene() {
        Bitmap img=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(img);
        canvas.drawColor(Color.rgb(113,143,100));
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Random random=new Random(83021827L);
        // Distinctive small shapes across the playable city region.
        for(int i=0;i<360;i++) {
            int x=70+random.nextInt(810);
            int y=95+random.nextInt(400);
            int width=6+random.nextInt(27);
            int height=5+random.nextInt(24);
            p.setColor(Color.rgb(48+random.nextInt(150),
                    45+random.nextInt(148),40+random.nextInt(145)));
            canvas.drawRect(x,y,x+width,y+height,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1f+random.nextFloat()*2f);
            p.setColor(Color.rgb(random.nextInt(200),random.nextInt(200),
                    random.nextInt(200)));
            canvas.drawLine(x,y+height,x+width,y,p);
            canvas.drawCircle(x+width/2f,y+height/2f,3+random.nextInt(6),p);
            p.setStyle(Paint.Style.FILL);
        }
        // Distinct central landmark that also exists in the cropped reference.
        p.setColor(Color.rgb(154,97,58));
        canvas.drawRect(ORIGINAL_X-45,ORIGINAL_Y-38,
                ORIGINAL_X+45,ORIGINAL_Y+38,p);
        p.setColor(Color.rgb(32,46,57));
        Path roof=new Path();
        roof.moveTo(ORIGINAL_X-48,ORIGINAL_Y-32);
        roof.lineTo(ORIGINAL_X,ORIGINAL_Y-85);
        roof.lineTo(ORIGINAL_X+48,ORIGINAL_Y-32);
        roof.close();
        canvas.drawPath(roof,p);
        p.setColor(Color.rgb(233,210,126));
        for(int i=-30;i<=30;i+=15)
            canvas.drawCircle(ORIGINAL_X+i,ORIGINAL_Y+4,5,p);
        return img;
    }

    private static File write(Bitmap data,File file) throws Exception {
        File parent=file.getParentFile();
        if(parent!=null&&!parent.exists())Assert.assertTrue(parent.mkdirs());
        try(FileOutputStream output=new FileOutputStream(file)) {
            Assert.assertTrue(data.compress(Bitmap.CompressFormat.PNG,100,output));
        }
        return file;
    }

    @Test public void recognizesTranslatedBuildingWithNativeOpenCV() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Assert.assertTrue("OpenCV native library must load",BuildingVisionEngine.available());
        Bitmap reference=scene();
        Bitmap translated=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas cv=new Canvas(translated);
        cv.drawColor(Color.rgb(24,30,24));
        final int shiftX=64,shiftY=28;
        cv.drawBitmap(reference,shiftX,shiftY,new Paint(Paint.FILTER_BITMAP_FLAG));

        final String id="townhall";
        MarkerGeometry.Box area=MarkerGeometry.anchorCrop(W,H,ORIGINAL_X,ORIGINAL_Y);
        Assert.assertNotNull(area);
        Bitmap crop=Bitmap.createBitmap(reference,area.left,area.top,
                area.width,area.height);
        File scene=BuildingMarkerStore.sceneFile(context,id);
        File anchor=BuildingMarkerStore.imageFile(context,id);
        BuildingVisionEngine detector=new BuildingVisionEngine();
        try {
            write(reference,scene);write(crop,anchor);
            BuildingMarkerStore.save(context,id,ORIGINAL_X,ORIGINAL_Y,W,H,
                    scene.lastModified());
            BuildingMarkerStore.Marker marker=BuildingMarkerStore.get(context,id);
            Assert.assertNotNull(marker);
            BuildingVisionEngine.Frame frame=detector.prepare(translated);
            Assert.assertNotNull("OpenCV image preparation",frame);
            try {
                BuildingVisionEngine.Observation found=detector.locate(
                        frame,marker,scene,anchor);
                Assert.assertNotNull("Should verify scene geometry",found);
                Assert.assertTrue("Require full-scene context",found.scene);
                Assert.assertTrue("Verified inlier support",found.inliers>=16);
                float expectedX=(ORIGINAL_X+shiftX)/(float)(W-1);
                float expectedY=(ORIGINAL_Y+shiftY)/(float)(H-1);
                Assert.assertEquals("X moved with camera",expectedX,found.x,.025f);
                Assert.assertEquals("Y moved with camera",expectedY,found.y,.025f);
            } finally {frame.close();}
            Bitmap blank=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
            blank.eraseColor(Color.BLACK);
            BuildingVisionEngine.Frame empty=detector.prepare(blank);
            Assert.assertNotNull(empty);
            try {
                Assert.assertNull("Blank screen must not be identified as townhall",
                        detector.locate(empty,marker,scene,anchor));
            } finally {empty.close();blank.recycle();}
        } finally {
            detector.reset();
            crop.recycle();reference.recycle();translated.recycle();
            BuildingMarkerStore.delete(context,id);
        }
    }
}
