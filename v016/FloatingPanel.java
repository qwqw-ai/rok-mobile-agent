package com.rok.mobileagent;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Opt-in control shown only while Rise of Kingdoms is foreground. */
public final class FloatingPanel {
    private final AgentAccessibilityService service;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams params;
    private LinearLayout root, menu;
    private TextView details;
    private boolean foreground, suppressed, expanded;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (root == null) return;
            details.setText(service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                    .getString("screen_state", "Экран: ещё не проверен") + "\n" +
                    service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                    .getString("status", "Готово"));
            handler.postDelayed(this, 1200);
        }
    };
    public FloatingPanel(AgentAccessibilityService service) {
        this.service = service;
        this.wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
    }
    private int dp(int v) { return Math.round(v * service.getResources().getDisplayMetrics().density); }
    private GradientDrawable bg(int fill, int radius) {
        GradientDrawable b = new GradientDrawable();
        b.setColor(fill);
        b.setCornerRadius(dp(radius));
        b.setStroke(dp(1), Color.rgb(222, 174, 77));
        return b;
    }
    public boolean enabled() {
        return service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                .getBoolean("overlay_enabled", false);
    }
    public void enable(boolean enabled) {
        service.getSharedPreferences("agent", Context.MODE_PRIVATE).edit()
                .putBoolean("overlay_enabled", enabled).apply();
        sync(foreground);
    }
    public void sync(boolean gameForeground) {
        foreground = gameForeground;
        if (!enabled() || !foreground) remove();
        else if (root == null) show();
    }
    public boolean suspend() {
        if (root == null || suppressed) return false;
        suppressed = true;
        root.setVisibility(View.INVISIBLE);
        return true;
    }
    public void resume(boolean wasSuspended) {
        if (!wasSuspended) return;
        suppressed = false;
        if (root != null && enabled() && foreground) root.setVisibility(View.VISIBLE);
    }
    private Button action(String name, Runnable code) {
        Button b = new Button(service);
        b.setText(name);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Color.WHITE);
        b.setBackground(bg(Color.rgb(33, 67, 103), 10));
        b.setOnClickListener(v -> code.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(240), dp(43));
        p.topMargin = dp(4);
        b.setLayoutParams(p);
        return b;
    }
    private void show() {
        try {
            root = new LinearLayout(service);
            root.setOrientation(LinearLayout.VERTICAL);
            Button toggle = new Button(service);
            toggle.setText("RoK");
            toggle.setAllCaps(false);
            toggle.setTextColor(Color.WHITE);
            toggle.setBackground(bg(Color.rgb(24, 49, 82), 24));
            root.addView(toggle, new LinearLayout.LayoutParams(dp(58), dp(58)));
            menu = new LinearLayout(service);
            menu.setOrientation(LinearLayout.VERTICAL);
            menu.setPadding(dp(10), dp(8), dp(10), dp(10));
            menu.setBackground(bg(Color.rgb(21, 36, 57), 12));
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dp(260), -2);
            menuParams.topMargin = dp(5);
            root.addView(menu, menuParams);
            menu.setVisibility(View.GONE);
            TextView title = new TextView(service);
            title.setText("RoK Mobile Agent 0.1.6");
            title.setTextColor(Color.rgb(255, 213, 120));
            title.setTextSize(15);
            menu.addView(title);
            details = new TextView(service);
            details.setTextColor(Color.WHITE);
            details.setTextSize(11);
            details.setMaxLines(4);
            menu.addView(details);
            menu.addView(action("Определить экран", () -> {
                collapse(); service.detectGameScreenAfterLaunch();
            }));
            menu.addView(action("Снимок игры", () -> {
                collapse(); service.captureAfterLaunch();
            }));
            menu.addView(action("СТОП", () -> {
                service.stopNow("Остановлено из плавающей панели"); collapse();
            }));
            menu.addView(action("Открыть RoK Agent", () -> {
                collapse();
                Intent i = new Intent(service, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                service.startActivity(i);
            }));
            menu.addView(action("Скрыть кнопку", () -> enable(false)));

            params = new WindowManager.LayoutParams(-2, -2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.LEFT;
            int sw = service.getResources().getDisplayMetrics().widthPixels;
            params.x = Math.max(0, Math.min(sw-dp(66),
                    service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                    .getInt("floating_x", sw-dp(75))));
            params.y = Math.max(dp(24), service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                    .getInt("floating_y", dp(150)));
            toggle.setOnClickListener(v -> expand(!expanded));
            toggle.setOnTouchListener(new View.OnTouchListener() {
                float startX, startY;
                int x, y;
                boolean moved;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        startX=e.getRawX(); startY=e.getRawY();
                        x=params.x; y=params.y; moved=false; return true;
                    }
                    if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                        float dx=e.getRawX()-startX, dy=e.getRawY()-startY;
                        if (Math.abs(dx)+Math.abs(dy)>dp(9)) moved=true;
                        if (moved && root!=null) {
                            params.x=Math.max(0,Math.min(x+Math.round(dx),
                                    service.getResources().getDisplayMetrics().widthPixels-dp(66)));
                            params.y=Math.max(dp(25),Math.min(y+Math.round(dy),
                                    service.getResources().getDisplayMetrics().heightPixels-dp(85)));
                            wm.updateViewLayout(root,params);
                        }
                        return true;
                    }
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        if (!moved) v.performClick();
                        else service.getSharedPreferences("agent",Context.MODE_PRIVATE)
                                .edit().putInt("floating_x",params.x)
                                .putInt("floating_y",params.y).apply();
                        return true;
                    }
                    return true;
                }
            });
            wm.addView(root,params);
            handler.removeCallbacks(refresh);
            handler.post(refresh);
        } catch (RuntimeException e) {
            remove();
            android.util.Log.e("RoKAgent", "Floating overlay unavailable", e);
        }
    }
    private void expand(boolean on) {
        expanded = on;
        if (menu != null) menu.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on && root != null) {
            int maxX = service.getResources().getDisplayMetrics().widthPixels-dp(268);
            params.x=Math.max(0,Math.min(params.x,maxX));
            wm.updateViewLayout(root,params);
        }
    }
    private void collapse() { expand(false); }
    public void remove() {
        handler.removeCallbacks(refresh);
        if (root != null) {
            try { wm.removeView(root); } catch (RuntimeException ignored) { }
            root=null;
        }
        menu=null; details=null; expanded=false; suppressed=false;
    }
}
