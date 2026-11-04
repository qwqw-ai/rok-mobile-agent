package com.rok.mobileagent.vision;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import com.rok.mobileagent.BuildingMarkerStore;
import com.rok.mobileagent.MarkerGeometry;
import com.rok.mobileagent.SceneVariantStore;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import org.opencv.android.OpenCVLoader;
import org.opencv.android.Utils;
import org.opencv.calib3d.Calib3d;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.DMatch;
import org.opencv.core.KeyPoint;
import org.opencv.core.Mat;
import org.opencv.core.MatOfDMatch;
import org.opencv.core.MatOfKeyPoint;
import org.opencv.core.MatOfPoint2f;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.features2d.AKAZE;
import org.opencv.features2d.BFMatcher;
import org.opencv.imgproc.Imgproc;

/**
 * v0.3.0 building vision, independent of the older sampled-RGB ScreenMatcher.
 *
 * 1) Recognize the *reference city scene* through AKAZE keypoints + RANSAC.
 *    The building's original point is then projected with the scene geometry.
 * 2) When an old 0.2.8 marker has no scene reference (or the view only partly
 *    overlaps), attempt strict, geometrically verified local re-identification.
 * 3) Never return a positive detection from unverified pixel similarity.
 *
 * Local-only. References, descriptors and screenshots are not sent to a server.
 * This module reports observations; it never initiates accessibility gestures.
 */
public final class BuildingVisionEngine {
    private static final int MAX_WIDTH=960;
    private static volatile boolean attempted, ready;
    private final LinkedHashMap<String,Reference> references =
            new LinkedHashMap<>(12,.75f,true);
    private static final int MAX_REFERENCES=8;

    public static synchronized boolean available() {
        if(!attempted) {
            attempted=true;
            try { ready=OpenCVLoader.initLocal(); }
            catch (Throwable error) {
                ready=false;
                Log.e("RoKVision","OpenCV initialization failed",error);
            }
        }
        return ready;
    }

    public static final class Frame implements AutoCloseable {
        final Mat gray, descriptors;
        final MatOfKeyPoint points;
        final KeyPoint[] keypoints;
        final double resize;
        final int originalWidth,originalHeight;
        Frame(Mat gray,MatOfKeyPoint points,Mat descriptors,
              double resize,int originalWidth,int originalHeight) {
            this.gray=gray;this.points=points;this.descriptors=descriptors;
            this.keypoints=points.toArray();this.resize=resize;
            this.originalWidth=originalWidth;this.originalHeight=originalHeight;
        }
        @Override public void close() {
            gray.release();points.release();descriptors.release();
        }
        boolean usable(){return descriptors!=null&&!descriptors.empty()&&keypoints.length>=16;}
    }

    public static final class Observation {
        public final float x,y,confidence;
        public final int inliers;
        public final boolean scene;
        public final String reason;
        Observation(float x,float y,float confidence,int inliers,
                    boolean scene,String reason) {
            this.x=x;this.y=y;this.confidence=confidence;this.inliers=inliers;
            this.scene=scene;this.reason=reason;
        }
    }

    public static final class Motion {
        public final boolean verified;
        public final float pixelDistance;
        public final float zoom;
        public final int inliers;
        Motion(boolean verified,float pixelDistance,float zoom,int inliers){
            this.verified=verified;this.pixelDistance=pixelDistance;
            this.zoom=zoom;this.inliers=inliers;
        }
    }

    private static final class Reference {
        final long modified;
        final Frame data;
        Reference(long modified,Frame data){this.modified=modified;this.data=data;}
        void close(){data.close();}
    }

    /** Call from a background thread. Every Frame must be closed after a scan. */
    public Frame prepare(Bitmap bitmap) {
        if(!available()||bitmap==null||bitmap.isRecycled())return null;
        return extract(bitmap,true);
    }

    public synchronized void reset() {
        for(Reference ref:references.values())ref.close();
        references.clear();
    }

    /** Returns null instead of guessing if either geometric verification fails. */
    public synchronized Observation locate(Frame live, BuildingMarkerStore.Marker marker,
                                           File sceneFile,File cropFile) {
        if(live==null||!live.usable()||marker==null)return null;
        int px=MarkerGeometry.denormalized(marker.x,marker.screenWidth);
        int py=MarkerGeometry.denormalized(marker.y,marker.screenHeight);
        try {
            if(sceneFile!=null&&sceneFile.isFile()) {
                Frame reference=load("scene:"+marker.id,sceneFile,true);
                if(reference!=null&&reference.usable()) {
                    Observation hit=project(reference,live,px,py,true);
                    if(hit!=null)return hit;
                }
            }
            if(cropFile!=null&&cropFile.isFile()) {
                Frame reference=load("crop:"+marker.id,cropFile,false);
                MarkerGeometry.Box box=MarkerGeometry.anchorCrop(
                        marker.screenWidth,marker.screenHeight,px,py);
                if(reference!=null&&reference.usable()&&box!=null) {
                    Observation hit=project(reference,live,px-box.left,py-box.top,false);
                    if(hit!=null)return hit;
                }
            }
        } catch(RuntimeException error) {
            Log.w("RoKVision","Could not verify marker "+marker.id,error);
        }
        return null;
    }

    /**
     * Search user-labelled scene viewpoints independently. A conflicting pair of
     * successful projections is an ambiguous result, not permission to guess.
     * Small crops remain a compatibility fallback only for legacy markers
     * without a complete reference scene.
     */
    public synchronized Observation locateAcrossViews(Frame live,
            BuildingMarkerStore.Marker marker,
            List<SceneVariantStore.View> views,File legacyCrop) {
        if(live==null || !live.usable() || marker==null)return null;
        if(views==null || views.isEmpty())
            return locate(live,marker,null,legacyCrop);
        Observation best=null;
        try {
            for(SceneVariantStore.View view:views) {
                if(view==null || view.file==null || !view.file.isFile())continue;
                Frame reference=load("multi:"+marker.id+":"+view.file.getName(),
                        view.file,true);
                if(reference==null || !reference.usable())continue;
                Observation hit=project(reference,live,view.anchorX,view.anchorY,true);
                if(hit==null)continue;
                if(best!=null && (Math.abs(best.x-hit.x)>.045f ||
                                  Math.abs(best.y-hit.y)>.07f)) {
                    Log.w("RoKVision","Conflicting scene viewpoints for "+marker.id);
                    return null;
                }
                if(best==null || hit.inliers>best.inliers)best=hit;
            }
        } catch(RuntimeException error) {
            Log.w("RoKVision","Multi-view matching failed for "+marker.id,error);
            return null;
        }
        return best;
    }

    /** Visual proof that a camera gesture moved the city (not proof of target visibility). */
    public Motion estimateMotion(Bitmap before,Bitmap after) {
        if(before==null||after==null||!available())
            return new Motion(false,0,1,0);
        Frame a=null,b=null;
        try {
            a=extract(before,true);b=extract(after,true);
            Verified model=verify(a,b,true,new Point(a.gray.cols()*.5,a.gray.rows()*.5));
            if(model==null)return new Motion(false,0,1,0);
            Point center=model.projected;
            double dist=Math.hypot(center.x-b.gray.cols()*.5,center.y-b.gray.rows()*.5);
            return new Motion(true,(float)(dist/b.resize),
                    (float)(model.zoom*a.resize/b.resize),model.inliers);
        } catch(RuntimeException error) {
            return new Motion(false,0,1,0);
        } finally {
            if(a!=null)a.close();
            if(b!=null)b.close();
        }
    }

    private Observation project(Frame reference,Frame live,int px,int py,boolean scene) {
        Point center=new Point(px*reference.resize,py*reference.resize);
        Verified model=verify(reference,live,scene,center);
        if(model==null)return null;
        float x=(float)(model.projected.x/live.resize);
        float y=(float)(model.projected.y/live.resize);
        if(!Float.isFinite(x)||!Float.isFinite(y)||
                x<live.originalWidth*.04f||x>live.originalWidth*.96f||
                y<live.originalHeight*.11f||y>live.originalHeight*.90f)
            return null;
        return new Observation(
            MarkerGeometry.normalized(Math.round(x),live.originalWidth),
            MarkerGeometry.normalized(Math.round(y),live.originalHeight),
            model.quality,model.inliers,scene,
            scene?"AKAZE/RANSAC: окружение здания":"AKAZE/RANSAC: само здание");
    }

    private static final class Verified {
        final Point projected;
        final int inliers;
        final float quality;
        final double zoom;
        Verified(Point projected,int inliers,float quality,double zoom) {
            this.projected=projected;this.inliers=inliers;
            this.quality=quality;this.zoom=zoom;
        }
    }

    private Verified verify(Frame reference,Frame live,boolean scene,Point anchor) {
        if(reference==null||live==null||!reference.usable()||!live.usable())return null;
        BFMatcher matcher=BFMatcher.create(Core.NORM_HAMMING,false);
        List<MatOfDMatch> neighbors=new ArrayList<>();
        MatOfPoint2f src=new MatOfPoint2f(),dst=new MatOfPoint2f();
        Mat inlierMask=new Mat(),h=null;
        MatOfPoint2f transformed=null;
        try {
            matcher.knnMatch(reference.descriptors,live.descriptors,neighbors,2);
            ArrayList<DMatch> pairs=new ArrayList<>();
            for(MatOfDMatch list:neighbors) {
                DMatch[] a=list.toArray();
                if(a.length>=2&&a[0].distance < a[1].distance*.76f)
                    pairs.add(a[0]);
            }
            // A single repeated roof/texture feature must not count multiple times.
            Collections.sort(pairs,(a,b)->Float.compare(a.distance,b.distance));
            HashSet<Integer> uniqueTrain=new HashSet<>();
            List<Point> from=new ArrayList<>(),to=new ArrayList<>();
            for(DMatch pair:pairs) {
                if(!uniqueTrain.add(pair.trainIdx))continue;
                from.add(reference.keypoints[pair.queryIdx].pt);
                to.add(live.keypoints[pair.trainIdx].pt);
            }
            if(from.size()<(scene?24:15))return null;
            src.fromList(from);dst.fromList(to);
            h=Calib3d.findHomography(src,dst,Calib3d.RANSAC,3.0,inlierMask);
            if(h==null||h.empty()||h.rows()!=3)return null;
            Point[] basis={anchor,new Point(anchor.x+32,anchor.y),
                    new Point(anchor.x,anchor.y+32)};
            MatOfPoint2f test=new MatOfPoint2f(basis);
            transformed=new MatOfPoint2f();
            Core.perspectiveTransform(test,transformed,h);
            test.release();
            Point[] points=transformed.toArray();
            if(points.length!=3)return null;
            double lenX=Math.hypot(points[1].x-points[0].x,points[1].y-points[0].y)/32.;
            double lenY=Math.hypot(points[2].x-points[0].x,points[2].y-points[0].y)/32.;
            double zoom=Math.sqrt(lenX*lenY);
            double dot=((points[1].x-points[0].x)*(points[2].x-points[0].x)+
                    (points[1].y-points[0].y)*(points[2].y-points[0].y))/(32.*32.);
            if(!Double.isFinite(zoom)||lenX<=0||lenY<=0||
                    Math.abs(dot/(lenX*lenY))>.42||lenX/lenY>1.65||lenY/lenX>1.65)
                return null;

            MatOfPoint2f predictions=new MatOfPoint2f();
            Core.perspectiveTransform(src,predictions,h);
            Point[] projected=predictions.toArray();
            predictions.release();
            byte[] masks=new byte[(int)(inlierMask.total()*inlierMask.channels())];
            inlierMask.get(0,0,masks);
            List<Double> errors=new ArrayList<>();
            double minX=Double.POSITIVE_INFINITY,minY=Double.POSITIVE_INFINITY;
            double maxX=Double.NEGATIVE_INFINITY,maxY=Double.NEGATIVE_INFINITY;
            for(int i=0;i<from.size()&&i<masks.length;i++) {
                if((masks[i]&255)==0)continue;
                minX=Math.min(minX,from.get(i).x);maxX=Math.max(maxX,from.get(i).x);
                minY=Math.min(minY,from.get(i).y);maxY=Math.max(maxY,from.get(i).y);
                errors.add(Math.hypot(projected[i].x-to.get(i).x,
                                      projected[i].y-to.get(i).y));
            }
            if(errors.isEmpty())return null;
            Collections.sort(errors);
            double median=errors.get(errors.size()/2);
            SceneQualityGate.Verdict verdict=SceneQualityGate.check(
                scene,from.size(),errors.size(),median,
                (maxX-minX)/reference.gray.cols(),
                (maxY-minY)/reference.gray.rows(),zoom);
            if(!verdict.accepted)return null;
            return new Verified(points[0],errors.size(),verdict.confidence,zoom);
        } finally {
            for(MatOfDMatch item:neighbors)item.release();
            matcher.clear();
            src.release();dst.release();inlierMask.release();
            if(h!=null)h.release();
            if(transformed!=null)transformed.release();
        }
    }

    private Frame load(String key,File path,boolean scene) {
        Reference existing=references.get(key);
        if(existing!=null&&existing.modified==path.lastModified())return existing.data;
        if(existing!=null){references.remove(key);existing.close();}
        Bitmap bitmap=BitmapFactory.decodeFile(path.getAbsolutePath());
        if(bitmap==null)return null;
        Frame data;
        try {data=extract(bitmap,scene);}
        finally {bitmap.recycle();}
        if(data==null)return null;
        references.put(key,new Reference(path.lastModified(),data));
        while(references.size()>MAX_REFERENCES) {
            String oldest=references.keySet().iterator().next();
            references.remove(oldest).close();
        }
        return data;
    }

    private Frame extract(Bitmap bitmap,boolean scene) {
        double s=Math.min(1.,MAX_WIDTH/(double)bitmap.getWidth());
        int width=Math.max(1,(int)Math.round(bitmap.getWidth()*s));
        int height=Math.max(1,(int)Math.round(bitmap.getHeight()*s));
        Bitmap reduced=s==1.?bitmap:Bitmap.createScaledBitmap(bitmap,width,height,true);
        Mat rgba=new Mat(),gray=new Mat(),mask=null,emptyMask=new Mat();
        MatOfKeyPoint pts=new MatOfKeyPoint();
        Mat desc=new Mat();
        AKAZE detector=null;
        try {
            Utils.bitmapToMat(reduced,rgba);
            Imgproc.cvtColor(rgba,gray,Imgproc.COLOR_RGBA2GRAY);
            if(scene) {
                mask=Mat.zeros(height,width,CvType.CV_8UC1);
                Imgproc.rectangle(mask,new Point(width*.03,height*.13),
                    new Point(width*.97,height*.88),new Scalar(255),-1);
            }
            detector=AKAZE.create();
            detector.detectAndCompute(gray,mask==null?emptyMask:mask,pts,desc);
            return new Frame(gray,pts,desc,s,bitmap.getWidth(),bitmap.getHeight());
        } catch(RuntimeException failure) {
            gray.release();pts.release();desc.release();throw failure;
        } finally {
            rgba.release();
            emptyMask.release();
            if(mask!=null)mask.release();
            if(reduced!=bitmap)reduced.recycle();
        }
    }
}
