package com.rok.mobileagent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/**
 * A snapshot editor above RoK, plus non-touchable, read-only found-building pins.
 * No taps are ever sent to the game. The snapshot stays frozen while tagging so
 * a moving camera cannot corrupt the saved template coordinates.
 */
public final class GameMarkerOverlay {
    public interface Placement {
        void save(String buildingId, int imageX, int imageY, Bitmap source);
        void cancel();
    }
    public static final class Pin {
        public final String id, icon;
        public final float x,y;
        public Pin(String id,String icon,float x,float y) {
            this.id=id; this.icon=icon; this.x=x; this.y=y;
        }
    }
    private final Context context;
    private final WindowManager manager;
    private final ArrayList<Pin> pins=new ArrayList<>();
    private View pinsView;
    private View editorRoot;
    private Bitmap editorBitmap;
    private boolean pinSuspended;
    private int bg=Color.rgb(20,37,61);
    private int gold=Color.rgb(241,196,105);
    public GameMarkerOverlay(Context context) {
        this.context=context;
        manager=(WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }
    private int dp(int value) {
        return Math.round(value*context.getResources().getDisplayMetrics().density);
    }
    private WindowManager.LayoutParams params(boolean touchable) {
        int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if(!touchable)flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(
                -1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;
        return p;
    }
    private GradientDrawable panelBackground() {
        GradientDrawable d=new GradientDrawable();
        d.setColor(Color.argb(244,20,37,61));
        d.setCornerRadius(dp(12));
        d.setStroke(dp(1),gold);
        return d;
    }
    public boolean isEditing() { return editorRoot!=null; }

    public void showEditor(Bitmap snapshot,String selectedId,Placement listener) {
        closeEditor();
        if(snapshot==null)return;
        editorBitmap=snapshot;
        FrameLayout root=new FrameLayout(context);
        View snapshotView=new View(context) {
            private final Paint imagePaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            private final RectF bound=new RectF();
            @Override protected void onDraw(Canvas canvas) {
                if(editorBitmap==null)return;
                canvas.drawColor(Color.BLACK);
                float scale=Math.min(getWidth()/(float)editorBitmap.getWidth(),
                        getHeight()/(float)editorBitmap.getHeight());
                float w=editorBitmap.getWidth()*scale,h=editorBitmap.getHeight()*scale;
                bound.set((getWidth()-w)/2f,(getHeight()-h)/2f,
                        (getWidth()+w)/2f,(getHeight()+h)/2f);
                canvas.drawBitmap(editorBitmap,null,bound,imagePaint);
            }
            @Override public boolean onTouchEvent(MotionEvent event) {
                if(event.getActionMasked()!=MotionEvent.ACTION_UP)return true;
                if(editorBitmap==null || !bound.contains(event.getX(),event.getY()))
                    return true;
                int x=Math.max(0,Math.min(editorBitmap.getWidth()-1,
                        (int)((event.getX()-bound.left)*editorBitmap.getWidth()/bound.width())));
                int y=Math.max(0,Math.min(editorBitmap.getHeight()-1,
                        (int)((event.getY()-bound.top)*editorBitmap.getHeight()/bound.height())));
                if(editorRoot!=null) {
                    String id=(String)editorRoot.getTag();
                    if(BuildingCatalog.get(id)!=null)listener.save(id,x,y,editorBitmap);
                }
                return true;
            }
        };
        root.addView(snapshotView,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout toolbar=new LinearLayout(context);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setPadding(dp(8),dp(6),dp(8),dp(6));
        toolbar.setBackground(panelBackground());

        TextView title=new TextView(context);
        title.setText("📍 Выбери здание и коснись его");
        title.setTextColor(Color.WHITE);
        title.setTextSize(12);
        title.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.addView(title,new LinearLayout.LayoutParams(0,dp(45),1));

        Spinner picker=new Spinner(context);
        BuildingCatalog.Entry[] catalog=BuildingCatalog.entries();
        String[] names=new String[catalog.length];
        int initial=0;
        for(int i=0;i<catalog.length;i++){
            names[i]=catalog[i].icon+" "+catalog[i].label;
            if(catalog[i].id.equals(selectedId))initial=i;
        }
        ArrayAdapter<String> adapter=new ArrayAdapter<>(context,
                android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        root.setTag(catalog[initial].id);
        picker.setSelection(initial);
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,
                    View view,int position,long itemId) {
                root.setTag(catalog[position].id);
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        toolbar.addView(picker,new LinearLayout.LayoutParams(dp(155),dp(45)));

        Button cancel=new Button(context);
        cancel.setText("✕");
        cancel.setAllCaps(false);
        cancel.setTextColor(gold);
        cancel.setOnClickListener(v->{closeEditor(); listener.cancel();});
        toolbar.addView(cancel,new LinearLayout.LayoutParams(dp(48),dp(45)));

        FrameLayout.LayoutParams top=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
        top.setMargins(dp(8),dp(8),dp(8),0);
        root.addView(toolbar,top);
        editorRoot=root;
        try {manager.addView(root,params(true));}
        catch(RuntimeException ex){closeEditor();throw ex;}
    }

    public void closeEditor() {
        if(editorRoot!=null){
            try{manager.removeView(editorRoot);}catch(RuntimeException ignored){}
            editorRoot=null;
        }
        if(editorBitmap!=null){editorBitmap.recycle();editorBitmap=null;}
    }
    public void setPins(List<Pin> found) {
        pins.clear();
        if(found!=null)pins.addAll(found);
        if(pins.isEmpty()){removePins();return;}
        if(pinsView==null) {
            View surface=new View(context){
                private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas canvas) {
                    for(Pin marker:pins) {
                        float x=getWidth()*marker.x,y=getHeight()*marker.y;
                        paint.setColor(Color.argb(220,25,96,77));
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawCircle(x,y,dp(11),paint);
                        paint.setColor(gold);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(dp(1));
                        canvas.drawCircle(x,y,dp(11),paint);
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.WHITE);
                        paint.setTextSize(dp(13));
                        paint.setTextAlign(Paint.Align.CENTER);
                        canvas.drawText(marker.icon,x,y+dp(5),paint);
                    }
                }
            };
            pinsView=surface;
            try{manager.addView(surface,params(false));}
            catch(RuntimeException ex){pinsView=null;return;}
        }
        if(pinsView!=null) {
            pinsView.setVisibility(pinSuspended?View.INVISIBLE:View.VISIBLE);
            pinsView.invalidate();
        }
    }
    public boolean suspendPins(){
        if(pinsView==null || pinSuspended)return false;
        pinSuspended=true;
        pinsView.setVisibility(View.INVISIBLE);
        return true;
    }
    public void resumePins(boolean suspended){
        if(!suspended)return;
        pinSuspended=false;
        if(pinsView!=null && !pins.isEmpty()) pinsView.setVisibility(View.VISIBLE);
    }
    public void removePins() {
        if(pinsView!=null){
            try{manager.removeView(pinsView);}catch(RuntimeException ignored){}
            pinsView=null;
        }
        pins.clear();
        pinSuspended=false;
    }
    public void remove() {
        closeEditor();
        removePins();
    }
}
