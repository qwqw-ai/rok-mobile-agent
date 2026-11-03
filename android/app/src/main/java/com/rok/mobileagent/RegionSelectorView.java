package com.rok.mobileagent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Draw a screenshot and let the user drag a rectangle to crop a button image. */
public final class RegionSelectorView extends View {
    private Bitmap screenshot;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF imageBounds = new RectF();
    private float x0, y0, x1, y1;
    private boolean selected;

    public RegionSelectorView(Context context) {
        super(context);
        setMinimumHeight(dp(240));
        outline.setColor(Color.rgb(255, 192, 50));
        outline.setStrokeWidth(dp(3));
        outline.setStyle(Paint.Style.STROKE);
    }

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density); }

    public void setScreenshot(Bitmap bitmap) {
        screenshot = bitmap;
        selected = false;
        invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int h = screenshot == null ? dp(240) : (int) (width * (float) screenshot.getHeight() / screenshot.getWidth());
        setMeasuredDimension(width, Math.max(dp(180), Math.min(dp(420), h)));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.rgb(21, 24, 31));
        if (screenshot == null) {
            paint.setColor(Color.WHITE);
            paint.setTextSize(dp(15));
            canvas.drawText("Нет снимка: нажми «Снимок»", dp(12), dp(32), paint);
            return;
        }
        float factor = Math.min(getWidth() / (float) screenshot.getWidth(),
                getHeight() / (float) screenshot.getHeight());
        float width = screenshot.getWidth() * factor;
        float height = screenshot.getHeight() * factor;
        float left = (getWidth() - width) / 2;
        float top = (getHeight() - height) / 2;
        imageBounds.set(left, top, left + width, top + height);
        paint.setColor(Color.WHITE);
        canvas.drawBitmap(screenshot, null, imageBounds, paint);
        if (selected) {
            canvas.drawRect(Math.min(x0, x1), Math.min(y0, y1),
                    Math.max(x0, x1), Math.max(y0, y1), outline);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (screenshot == null) return false;
        float xx = Math.max(imageBounds.left, Math.min(imageBounds.right, e.getX()));
        float yy = Math.max(imageBounds.top, Math.min(imageBounds.bottom, e.getY()));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                x0 = x1 = xx;
                y0 = y1 = yy;
                selected = true;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                x1 = xx;
                y1 = yy;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                x1 = xx;
                y1 = yy;
                getParent().requestDisallowInterceptTouchEvent(false);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                selected = false;
                invalidate();
                return true;
        }
        return true;
    }

    public Bitmap getSelectedCrop() {
        return getSelectedCrop(40,40);
    }

    public Bitmap getSelectedCrop(int minWidth,int minHeight) {
        if (screenshot == null || !selected || imageBounds.width() < 1) return null;
        float fx = screenshot.getWidth() / imageBounds.width();
        float fy = screenshot.getHeight() / imageBounds.height();
        int left = (int) ((Math.min(x0, x1) - imageBounds.left) * fx);
        int top = (int) ((Math.min(y0, y1) - imageBounds.top) * fy);
        int right = (int) ((Math.max(x0, x1) - imageBounds.left) * fx);
        int bottom = (int) ((Math.max(y0, y1) - imageBounds.top) * fy);
        left = Math.max(0, Math.min(screenshot.getWidth() - 1, left));
        top = Math.max(0, Math.min(screenshot.getHeight() - 1, top));
        right = Math.max(left + 1, Math.min(screenshot.getWidth(), right));
        bottom = Math.max(top + 1, Math.min(screenshot.getHeight(), bottom));
        if (right - left < minWidth || bottom - top < minHeight) return null;
        return Bitmap.createBitmap(screenshot, left, top, right - left, bottom - top);
    }
}
