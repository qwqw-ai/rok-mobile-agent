package com.rok.mobileagent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.rok.mobileagent.vision.InfoButtonFinder;
import com.rok.mobileagent.vision.MenuTextOcr;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Android-native regression: the actual MIT-licensed RoK info-icon template
 * must match inside a synthetic frame and cannot match a blank city.
 * OCR is run on Cyrillic menu text with the packaged offline model.
 * No game APK, credentials, account, or gestures are required.
 */
@RunWith(AndroidJUnit4.class)
public final class VerifiedCityExplorerRuntimeTest {

    @Test public void findsInformationIconAndRejectsBlankCity() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap screen=Bitmap.createBitmap(960,600,Bitmap.Config.ARGB_8888);
        screen.eraseColor(Color.rgb(64,109,56));
        Bitmap icon;
        try(java.io.InputStream stream=context.getAssets().open(
                "legacy_rok/building_info_button.png")) {
            icon=BitmapFactory.decodeStream(stream);
        }
        Assert.assertNotNull("Upstream info icon bundled inside APK",icon);
        Canvas canvas=new Canvas(screen);
        canvas.drawBitmap(icon,490,290,new Paint(Paint.FILTER_BITMAP_FLAG));
        InfoButtonFinder finder=new InfoButtonFinder(context);
        try {
            InfoButtonFinder.Hit hit=finder.find(screen,480,315);
            Assert.assertNotNull("Image template should find selected-info action",hit);
            Assert.assertEquals(490+icon.getWidth()/2,hit.x,5);
            Assert.assertEquals(290+icon.getHeight()/2,hit.y,5);
            screen.eraseColor(Color.rgb(64,109,56));
            Assert.assertNull("Empty city should not produce info icon",
                    finder.find(screen,480,315));
        } finally {icon.recycle();screen.recycle();}
    }

    @Test public void russianMenuHeadingHasLocalOcrModel() {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap screen=Bitmap.createBitmap(960,600,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(screen);
        canvas.drawColor(Color.rgb(58,107,65));
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(12,62,129));
        canvas.drawRoundRect(235,85,725,174,18,18,paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(54);
        paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));
        canvas.drawText("Ратуша",370,149,paint);
        MenuTextOcr ocr=new MenuTextOcr(context);
        try {
            MenuTextOcr.Reading reading=ocr.identifyQuick(screen);
            Assert.assertNotNull("Offline Russian OCR must read the menu title",reading);
            Assert.assertEquals("townhall",reading.id);
            // Empty scene is not falsely labelled as either building.
            screen.eraseColor(Color.rgb(58,107,65));
            Assert.assertNull("Blank city has no title",ocr.identifyQuick(screen));
        } finally {ocr.close();screen.recycle();}
    }
}
