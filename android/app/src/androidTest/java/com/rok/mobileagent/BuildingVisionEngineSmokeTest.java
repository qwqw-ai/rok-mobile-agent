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

    /**
     * Regression: preserve another view of the same object, then recover its
     * anchor after a real-size camera zoom and a change in scene brightness.
     */
    @Test public void followsTownhallAcrossSavedViewsAndZoom() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap bright=scene();
        Bitmap darker=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas darkCanvas=new Canvas(darker);
        darkCanvas.drawBitmap(bright,0,0,new Paint(Paint.FILTER_BITMAP_FLAG));
        darkCanvas.drawColor(Color.argb(68,5,10,48));

        final float scale=.64f,dx=170f,dy=72f;
        Bitmap zoomed=Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888);
        Canvas output=new Canvas(zoomed);
        output.drawColor(Color.rgb(25,36,43));
        Paint filtered=new Paint(Paint.FILTER_BITMAP_FLAG);
        output.save();
        output.translate(dx,dy);
        output.scale(scale,scale);
        output.drawBitmap(darker,0,0,filtered);
        output.restore();

        File current=BuildingMarkerStore.sceneFile(context,"townhall");
        File crop=BuildingMarkerStore.imageFile(context,"townhall");
        MarkerGeometry.Box roi=MarkerGeometry.anchorCrop(W,H,ORIGINAL_X,ORIGINAL_Y);
        Bitmap sample=Bitmap.createBitmap(bright,roi.left,roi.top,roi.width,roi.height);
        BuildingVisionEngine detector=new BuildingVisionEngine();
        try {
            write(bright,current);write(sample,crop);
            BuildingMarkerStore.save(context,"townhall",ORIGINAL_X,ORIGINAL_Y,
                    W,H,current.lastModified());
            SceneVariantStore.archiveBeforeReplace(context,"townhall");
            write(darker,current);
            BuildingMarkerStore.save(context,"townhall",ORIGINAL_X,ORIGINAL_Y,
                    W,H,current.lastModified());
            Assert.assertEquals("Old and new viewpoints retained",2,
                    SceneVariantStore.views(context,"townhall").size());
            BuildingVisionEngine.Frame live=detector.prepare(zoomed);
            Assert.assertNotNull(live);
            try {
                BuildingVisionEngine.Observation hit=detector.locateAcrossViews(live,
                        BuildingMarkerStore.get(context,"townhall"),
                        SceneVariantStore.views(context,"townhall"),crop);
                Assert.assertNotNull("Landmark survives night brightness and zoom",hit);
                Assert.assertTrue("Do not use a crop-only guess",hit.scene);
                Assert.assertEquals((ORIGINAL_X*scale+dx)/(W-1),hit.x,.035f);
                Assert.assertEquals((ORIGINAL_Y*scale+dy)/(H-1),hit.y,.035f);
            } finally {live.close();}
            BuildingVisionEngine.Motion motion=detector.estimateMotion(darker,zoomed);
            Assert.assertTrue("Native motion matching",motion.verified);
            Assert.assertEquals("Detected camera scale",scale,motion.zoom,.11f);
        } finally {
            detector.reset();
            BuildingMarkerStore.delete(context,"townhall");
            sample.recycle();bright.recycle();darker.recycle();zoomed.recycle();
        }
    }
}
