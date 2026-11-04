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
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Compact, opt-in Accessibility overlay. Only shown in Rise of Kingdoms.
 * No new Android permission required. Captures hide the overlay automatically.
 * The suggestion is read-only: no purchase, tap, training, or spending here.
 */
public final class FloatingPanel {
    private final AgentAccessibilityService service;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams params;
    private LinearLayout root;
    private ScrollView scroll;
    private TextView stateText;
    private TextView adviceText;
    private Button markersButton;
    private boolean foreground, suppressed, expanded;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (root == null) return;
            String current = service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                    .getString("screen_state", "Экран: ещё не проверен");
            android.content.SharedPreferences prefs =
                    service.getSharedPreferences("agent", Context.MODE_PRIVATE);
            String advice = prefs.getString("recommendation_title", "Нажми «Анализ» для совета");
            long analyzed = prefs.getLong("analysis_timestamp", 0L);
            boolean stale = analyzed <= 0L ||
                    System.currentTimeMillis() - analyzed > 60000L;
            String scanStatus=prefs.getString("status","");
            boolean markerStatus=scanStatus.startsWith("Найдено зданий:")
                    || scanStatus.startsWith("Поиск")
                    || scanStatus.startsWith("Найдено:");
            if (stateText != null) stateText.setText(markerStatus
                    ? scanStatus : stale?"Анализ ещё не обновлён":shortState(current));
            if (adviceText != null) adviceText.setText(
                    stale ? "Нажми «Анализ + совет» для свежего результата" : advice);
            if(markersButton!=null)markersButton.setText(
                    service.isMarkerTrackingEnabled() ? "Метки: вкл" : "Метки: выкл");
            handler.postDelayed(this, 1200);
        }
    };

    public FloatingPanel(AgentAccessibilityService service) {
        this.service = service;
        wm = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
    }

    private int dp(int v) {
        return Math.round(v * service.getResources().getDisplayMetrics().density);
    }
    private GradientDrawable background(int fill, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), Color.rgb(204, 158, 69));
        return shape;
    }
    private static String shortState(String full) {
        if (full == null) return "Экран не проверен";
        if (full.startsWith("Экран: ")) full = full.substring("Экран: ".length());
        int scoreStart = full.indexOf(" (");
        if (scoreStart >= 0) full = full.substring(0, scoreStart);
        return full;
    }
    public boolean enabled() {
        return service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                .getBoolean("overlay_enabled", false);
    }
    public void enable(boolean value) {
        service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                .edit().putBoolean("overlay_enabled", value).apply();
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

    private Button button(String label, Runnable action) {
        Button b = new Button(service);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(10);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(2), 0, dp(2), 0);
        b.setBackground(background(Color.rgb(78, 53, 35), 8));
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private Button row(LinearLayout container,
                     String first, Runnable firstAction,
                     String second, Runnable secondAction) {
        LinearLayout pair = new LinearLayout(service);
        pair.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pairParams = new LinearLayout.LayoutParams(-1, dp(32));
        pairParams.topMargin = dp(4);
        container.addView(pair, pairParams);
        Button left = button(first, firstAction);
        Button right = button(second, secondAction);
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(0, -1, 1f);
        leftParams.rightMargin = dp(3);
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 1f);
        rightParams.leftMargin = dp(3);
        pair.addView(left, leftParams);
        pair.addView(right, rightParams);
        return right;
    }

    private TextView text(String content, int size, int color) {
        TextView view = new TextView(service);
        view.setText(content);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setIncludeFontPadding(false);
        return view;
    }

    private void show() {
        try {
            root = new LinearLayout(service);
            root.setOrientation(LinearLayout.VERTICAL);
            Button toggle = button("♜", () -> expand(!expanded));
            toggle.setTextSize(21);
            toggle.setBackground(background(Color.rgb(62, 43, 31), 24));
            root.addView(toggle, new LinearLayout.LayoutParams(dp(40), dp(40)));

            scroll = new ScrollView(service);
            scroll.setFillViewport(false);
            scroll.setVerticalScrollBarEnabled(false);
            LinearLayout panel = new LinearLayout(service);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(5), dp(5), dp(5), dp(5));
            panel.setBackground(background(Color.argb(238, 49, 34, 26), 10));
            scroll.addView(panel, new ScrollView.LayoutParams(-1, -2));

            int availableHeight = service.getResources().getDisplayMetrics().heightPixels;
            int maxScroll = Math.min(dp(168), Math.max(dp(90), availableHeight - dp(55)));
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(dp(178), maxScroll);
            menuParams.topMargin = dp(4);
            root.addView(scroll, menuParams);
            scroll.setVisibility(View.GONE);

            panel.addView(text("♜ RoK Agent 0.2.8", 11, Color.rgb(248, 211, 140)));
            stateText = text("Проверка экрана", 10, Color.WHITE);
            stateText.setSingleLine(false);
            stateText.setMaxLines(2);
            stateText.setEllipsize(android.text.TextUtils.TruncateAt.END);
            panel.addView(stateText);
            adviceText = text("Нажми «Анализ»", 9, Color.rgb(228, 203, 174));
            adviceText.setMaxLines(1);
            panel.addView(adviceText);

            markersButton=row(panel, "＋ Метка", () -> {
                collapse();
                service.openMarkerEditor();
            }, "Метки: выкл", () -> {
                collapse();
                service.toggleMarkerTracking();
            });
            row(panel, "⌖ Камера", () -> {
                collapse();
                String id=service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                        .getString("selected_building","townhall");
                service.findBuildingWithCameraAfterLaunch(id);
            }, "✦ Анализ", () -> {
                collapse();
                service.detectGameScreenAfterLaunch();
            });
            row(panel, "■ СТОП", () -> {
                service.stopNow("Остановлено из плавающей панели");
                collapse();
            }, "⚙ Меню", () -> {
                collapse();
                Intent i=new Intent(service,MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
                service.startActivity(i);
            });

            params = new WindowManager.LayoutParams(-2, -2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.LEFT;
            int sw = service.getResources().getDisplayMetrics().widthPixels;
            int sh = service.getResources().getDisplayMetrics().heightPixels;
            params.x = Math.max(0, Math.min(sw-dp(43),
                    service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                            .getInt("floating_x", sw-dp(51))));
            params.y = Math.max(dp(12), Math.min(sh-dp(43),
                    service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                            .getInt("floating_y", dp(90))));
            toggle.setOnTouchListener(new View.OnTouchListener() {
                float startX, startY;
                int originalX, originalY;
                boolean moved;
                @Override public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            startX = event.getRawX();
                            startY = event.getRawY();
                            originalX = params.x;
                            originalY = params.y;
                            moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx = event.getRawX() - startX;
                            float dy = event.getRawY() - startY;
                            if (Math.abs(dx) + Math.abs(dy) > dp(8)) moved = true;
                            if (moved && root != null) {
                                params.x = Math.max(0, Math.min(
                                        originalX + Math.round(dx),
                                        service.getResources().getDisplayMetrics().widthPixels-dp(43)));
                                params.y = Math.max(dp(12), Math.min(
                                        originalY + Math.round(dy),
                                        service.getResources().getDisplayMetrics().heightPixels-dp(43)));
                                wm.updateViewLayout(root, params);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (!moved) v.performClick();
                            else service.getSharedPreferences("agent", Context.MODE_PRIVATE)
                                    .edit().putInt("floating_x", params.x)
                                    .putInt("floating_y", params.y).apply();
                            return true;
                    }
                    return true;
                }
            });
            wm.addView(root, params);
            handler.removeCallbacks(refresh);
            handler.post(refresh);
        } catch (RuntimeException error) {
            remove();
            android.util.Log.e("RoKAgent", "Cannot display compact overlay", error);
        }
    }

    private void expand(boolean value) {
        expanded = value;
        if (scroll == null || root == null) return;
        scroll.setVisibility(value ? View.VISIBLE : View.GONE);
        if (value) {
            int sw = service.getResources().getDisplayMetrics().widthPixels;
            int sh = service.getResources().getDisplayMetrics().heightPixels;
            int menuHeight = scroll.getLayoutParams().height + dp(42);
            params.x = Math.max(0, Math.min(params.x, sw - dp(180)));
            params.y = Math.max(dp(12), Math.min(params.y, sh - menuHeight - dp(12)));
        }
        wm.updateViewLayout(root, params);
    }
    private void collapse() { expand(false); }
    public void remove() {
        handler.removeCallbacks(refresh);
        if (root != null) {
            try { wm.removeView(root); } catch (RuntimeException ignored) {}
            root = null;
        }
        scroll = null;
        stateText = null;
        adviceText = null;
        markersButton = null;
        expanded = false;
        suppressed = false;
    }
}
