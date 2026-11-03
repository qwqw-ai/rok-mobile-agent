package com.rok.mobileagent;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.ColorSpace;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.graphics.BitmapFactory;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import com.rok.mobileagent.vision.ScreenDecisionEngine;
import com.rok.mobileagent.decision.TaskPlanner;
import com.rok.mobileagent.diagnostics.EventJournal;

/** Operates only on the official Android Rise of Kingdoms package.
 * All actions are explicitly started by the user, bounded to <=6 taps, and cancellable. */
public final class AgentAccessibilityService extends AccessibilityService {
    public static final String GAME_PACKAGE = "com.lilithgame.roc.gp";
    private static final float MIN_SCORE = 0.91f;
    private static final String CHANNEL = "rok_agent_control";
    private static AgentAccessibilityService current;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<String> runningNames = new ArrayList<>();
    private int token = 0;
    private boolean running = false;
    private String lastForegroundPackage = "";
    private FloatingPanel floatingPanel;

    public static AgentAccessibilityService instance() { return current; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        current = this;
        status("Сервис специальных возможностей активен");
        floatingPanel = new FloatingPanel(this);
        handler.postDelayed(() -> {
            if (floatingPanel != null) floatingPanel.sync(onGame());
        }, 700);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Управление RoK Agent", NotificationManager.IMPORTANCE_LOW));
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() != null &&
                (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        || event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
            lastForegroundPackage = event.getPackageName().toString();
            if (floatingPanel != null) floatingPanel.sync(onGame());
        }
    }

    public void setFloatingPanelEnabled(boolean enabled) {
        if (floatingPanel != null) floatingPanel.enable(enabled);
    }

    @Override public void onInterrupt() { stopNow("Прервано системой"); }
    @Override public void onDestroy() {
        if (floatingPanel != null) { floatingPanel.remove(); floatingPanel = null; }
        stopNow("Сервис отключён");
        current = null;
        super.onDestroy();
    }

    private void status(String message) {
        getSharedPreferences("agent", MODE_PRIVATE).edit().putString("status", message).apply();
        Log.i("RoKAgent", message);
    }

    private boolean onGame() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            CharSequence packageName = root.getPackageName();
            if (packageName != null) return GAME_PACKAGE.equals(packageName.toString());
        }
        return GAME_PACKAGE.equals(lastForegroundPackage);
    }

    private File screenshotFile() {
        File dir = new File(getFilesDir(), "captures");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, "latest.png");
    }

    private File templateFile(String name) {
        return new File(new File(getFilesDir(), "templates"), name + ".png");
    }

    public void captureAfterLaunch() {
        if (running) { status("Сначала останови текущую последовательность"); return; }
        int local = ++token;
        status("Через 5 секунд сделаю снимок экрана игры");
        handler.postDelayed(() -> {
            if (token != local) return;
            if (!onGame()) { status("Снимок отменён: на экране не Rise of Kingdoms"); return; }
            grabScreen(bitmap -> {
                if (token != local) { bitmap.recycle(); return; }
                try (FileOutputStream out = new FileOutputStream(screenshotFile())) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    status("Снимок готов. Вернись в RoK Mobile Agent и выдели кнопку");
                } catch (Exception e) { status("Ошибка сохранения снимка: " + e.getMessage()); }
                finally { bitmap.recycle(); }
            }, err -> status("Не удалось сделать снимок: " + err));
        }, 5000);
    }

    /** Read-only: inspect the active RoK screenshot without performing any gestures. */
    public void detectGameScreenAfterLaunch() {
        if (running) { status("Сначала останови сценарий"); return; }
        final int local = ++token;
        recordScreenState("Экран: проверка запланирована");
        status("Через 5 секунд определю экран без касаний");
        handler.postDelayed(() -> {
            if (local != token) return;
            if (!onGame()) {
                recordScreenState("Экран: НЕИЗВЕСТНО (игра не на переднем плане)");
                status("Проверка экрана отменена: игра не на переднем плане");
                return;
            }
            grabScreen(bitmap -> {
                if (local != token) { bitmap.recycle(); return; }
                try {
                    // Save the exact frame used for classification for troubleshooting.
                    try (FileOutputStream out = new FileOutputStream(screenshotFile())) {
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                    }
                    boolean hasMap = hasTemplateVariant("map");
                    boolean hasCity = hasTemplateVariant("city");
                    float scoreMap = hasMap ? navigationScore(bitmap, "map") : -1f;
                    float scoreCity = hasCity ? navigationScore(bitmap, "city") : -1f;
                    // Menu templates take precedence over underlying navigation icons.
                    float profileScore = menuScore(bitmap, "profile");
                    float buildingScore = menuScore(bitmap, "building");
                    float dialogScore = menuScore(bitmap, "dialog");
                    BuildingMatch namedBuilding = findNamedBuilding(bitmap);
                    ScreenDecisionEngine.Decision screen = ScreenDecisionEngine.resolve(
                            scoreMap, scoreCity, hasMap, hasCity,
                            profileScore, buildingScore, dialogScore,
                            namedBuilding == null ? null : namedBuilding.name,
                            namedBuilding == null ? -1f : namedBuilding.score,
                            namedBuilding == null ? -1f : namedBuilding.runnerUp);
                    String detail = String.format(java.util.Locale.US,
                            "map %.3f, city %.3f, profile %.3f, building %.3f, dialog %.3f",
                            scoreMap, scoreCity, profileScore, buildingScore, dialogScore);
                    if (namedBuilding != null) {
                        detail += String.format(java.util.Locale.US,
                                ", образец %s %.3f, другой %.3f",
                                namedBuilding.name, namedBuilding.score, namedBuilding.runnerUp);
                    }
                    recordScreenState("Экран: " + screen.label + " (" + detail + ")",
                            screen.reason, screen);
                    status("Проверка экрана выполнена без касаний");
                } catch (Exception e) {
                    recordScreenState("Экран: НЕИЗВЕСТНО (ошибка распознавания)");
                    status("Ошибка определения экрана: " + e.getClass().getSimpleName());
                } finally {
                    bitmap.recycle();
                }
            }, err -> {
                if (local != token) return;
                recordScreenState("Экран: НЕИЗВЕСТНО (ошибка снимка)");
                status("Ошибка снимка: " + err);
            });
        }, 5000);
    }

    private void recordScreenState(String message) {
        recordScreenState(message, "Снимок не подтверждён или анализ ещё выполняется.", null);
    }

    private void recordScreenState(String message, String reason,
                                   ScreenDecisionEngine.Decision decision) {
        long now = System.currentTimeMillis();
        RecommendationEngine.Advice advice = RecommendationEngine.forScreenMessage(message);
        ScreenDecisionEngine.Decision resolved = decision != null ? decision
                : new ScreenDecisionEngine.Decision(
                        ScreenDecisionEngine.Kind.UNKNOWN, "", "НЕИЗВЕСТНО",
                        "Требуется новый снимок", -1f);
        TaskPlanner.Plan plan = TaskPlanner.plan(resolved);
        android.content.SharedPreferences prefs = getSharedPreferences("agent", MODE_PRIVATE);
        String eventLog = EventJournal.append(prefs.getString("diagnostic_events", ""),
                now, resolved.label, reason);
        android.content.SharedPreferences.Editor editor = prefs.edit()
                .putString("screen_state", message)
                .putString("vision_reason", reason)
                .putString("recommendation_title", advice.title)
                .putString("recommendation_reason", advice.reason)
                .putString("planned_task", plan.task)
                .putString("planned_task_status", plan.status)
                .putString("planned_task_evidence", plan.evidenceNeeded)
                .putString("diagnostic_events", eventLog)
                .putLong("recommendation_timestamp", now);
        // Pending work is not a completed observation.
        if (decision != null) editor.putLong("analysis_timestamp", now);
        else editor.putLong("analysis_timestamp", 0L);
        editor.apply();
    }

    private boolean hasTemplateVariant(String name) {
        return templateFile(name).isFile() || templateFile(name + "_night").isFile();
    }

    /** Template folder is derived from templateFile(), never guessed.
     * Only names matching the named-building convention are considered. */
    private static final class BuildingMatch {
        final String name;
        final float score;
        final float runnerUp;
        BuildingMatch(String name, float score, float runnerUp) {
            this.name = name;
            this.score = score;
            this.runnerUp = runnerUp;
        }
    }

    private BuildingMatch findNamedBuilding(Bitmap bitmap) {
        File sample = templateFile("building");
        File folder = sample.getParentFile();
        if (folder == null || !folder.isDirectory()) return null;
        String fileExample = sample.getName();
        if (!fileExample.startsWith("building")) return null;
        String suffix = fileExample.substring("building".length());
        if (suffix.isEmpty()) return null;
        File[] candidates = folder.listFiles();
        if (candidates == null) return null;
        float best = -1f, runner = -1f;
        String bestName = null;
        for (File file : candidates) {
            if (!file.isFile()) continue;
            String filename = file.getName();
            if (!filename.endsWith(suffix) || filename.length() <= suffix.length()) continue;
            String name = filename.substring(0, filename.length() - suffix.length());
            // Skip night image alone: the base name will handle both variants.
            if (name.endsWith("_night")) continue;
            if (!NamedBuilding.isBuildingName(name)) continue;
            float score = menuScore(bitmap, name);
            if (score > best) {
                runner = best;
                best = score;
                bestName = name;
            } else if (score > runner) {
                runner = score;
            }
        }
        return bestName == null ? null : new BuildingMatch(bestName, best, runner);
    }

    private float menuScore(Bitmap bitmap, String name) {
        float score = -1f;
        for (String variant : new String[]{name, name + "_night"}) {
            File file = templateFile(variant);
            if (!file.isFile()) continue;
            Bitmap template = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (template == null) continue;
            try {
                ScreenMatcher.Result match = ScreenMatcher.locate(bitmap, template, false);
                if (match != null) score = Math.max(score, match.score);
            } finally {
                template.recycle();
            }
        }
        return score;
    }

    private float navigationScore(Bitmap bitmap, String name) {
        float score = -1f;
        for (String variant : new String[]{name, name + "_night"}) {
            File file = templateFile(variant);
            if (!file.isFile()) continue;
            Bitmap template = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (template == null) continue;
            try {
                ScreenMatcher.Result match = ScreenMatcher.locate(bitmap, template, true);
                if (match != null) score = Math.max(score, match.score);
            } finally {
                template.recycle();
            }
        }
        return score;
    }

    public void runSequence(List<String> targets) {
        if (running) { status("Последовательность уже запущена"); return; }
        if (targets == null || targets.isEmpty() || targets.size() > 6) {
            status("Нужно от 1 до 6 имён кнопок"); return;
        }
        for (String name : targets) {
            if (!name.matches("[a-z0-9_-]{1,25}") || !templateFile(name).exists()) {
                status("Нет сохранённого образца: " + name); return;
            }
        }
        runningNames.clear();
        runningNames.addAll(targets);
        running = true;
        final int local = ++token;
        getSharedPreferences("agent", MODE_PRIVATE).edit().putBoolean("allowed", true).apply();
        status("Последовательность запустится через 5 секунд. Открой игру");
        notifyRunning("Ожидание запуска игры…");
        handler.postDelayed(() -> executeStep(0, local), 5000);
    }

    public void stopNow(String message) {
        token++;
        running = false;
        runningNames.clear();
        getSharedPreferences("agent", MODE_PRIVATE).edit().putBoolean("allowed", false).apply();
        status(message);
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.cancel(17);
    }

    private boolean stillAllowed(int local) {
        return token == local && running && getSharedPreferences("agent", MODE_PRIVATE)
                .getBoolean("allowed", false);
    }

    private void executeStep(int index, int local) {
        executeStep(index, local, 0);
    }

    private void executeStep(int index, int local, int attempt) {
        if (!stillAllowed(local)) return;
        if (index >= runningNames.size()) { finish("Выполнено " + index + " действий"); return; }
        if (!onGame()) { finish("Остановлено: другая программа на экране"); return; }
        String target = runningNames.get(index);
        status("Шаг " + (index + 1) + "/" + runningNames.size() + ": ищу «" + target + "»");
        notifyRunning("Ищу кнопку: " + target);
        grabScreen(bitmap -> {
            if (!stillAllowed(local)) { bitmap.recycle(); return; }
            try {
                // Try the original button, then a separately saved night variant.
                ScreenMatcher.Result result = null;
                String[] variants = new String[] { target, target + "_night" };
                for (String variant : variants) {
                    File templatePath = templateFile(variant);
                    if (!templatePath.exists()) continue;
                    Bitmap tpl = BitmapFactory.decodeFile(templatePath.getAbsolutePath());
                    if (tpl == null) continue;
                    try {
                        ScreenMatcher.Result candidate = ScreenMatcher.locate(bitmap, tpl, target.equals("map") || target.equals("city"));
                        if (candidate != null && (result == null || candidate.score > result.score)) {
                            result = candidate;
                        }
                    } finally {
                        tpl.recycle();
                    }
                    if (result != null && result.score >= MIN_SCORE) break;
                }
                if (result == null || result.score < MIN_SCORE) {
                    if (attempt < 3) {
                        final int nextAttempt = attempt + 1;
                        status("Пока не найдено «" + target + "», повторяю поиск "
                                + nextAttempt + "/3");
                        handler.postDelayed(() -> executeStep(index, local, nextAttempt), 1500);
                        return;
                    }
                    finish("Не нашёл «" + target + "» (порог " + MIN_SCORE + ", оценка "
                            + (result == null ? "нет" : String.format(java.util.Locale.US, "%.3f", result.score)) + ")");
                    return;
                }
                if (!stillAllowed(local) || !onGame()) { finish("Остановлено: окно игры сменилось"); return; }
                int tapX = result.x;
                int tapY = result.y;
                Path path = new Path();
                path.moveTo(tapX, tapY);
                GestureDescription tap = new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(path, 0, 80)).build();
                boolean started = dispatchGesture(tap, new GestureResultCallback() {
                    @Override public void onCompleted(GestureDescription gestureDescription) {
                        if (!stillAllowed(local)) return;
                        status("Нажата «" + target + "»; проверяю следующий шаг");
                        handler.postDelayed(() -> executeStep(index + 1, local), 3000);
                    }
                    @Override public void onCancelled(GestureDescription gestureDescription) {
                        if (stillAllowed(local)) finish("Касание отменено системой");
                    }
                }, handler);
                if (!started) finish("Android не разрешил жест касания");
            } catch (Exception e) {
                finish("Ошибка шага: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            } finally {
                bitmap.recycle();
            }
        }, err -> { if (stillAllowed(local)) finish("Ошибка захвата: " + err); });
    }

    private void finish(String message) { stopNow(message); }

    private interface FrameReady { void accept(Bitmap bmp); }
    private interface FrameError { void accept(String reason); }

    private void grabScreen(FrameReady onReady, FrameError onError) {
        // Hide the overlay so it never becomes part of the image matcher input.
        final boolean hidden = floatingPanel != null && floatingPanel.suspend();
        handler.postDelayed(() -> {
          try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult screenshot) {
                    HardwareBuffer buffer = screenshot.getHardwareBuffer();
                    try {
                        ColorSpace colors = screenshot.getColorSpace();
                        Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, colors);
                        if (hardware == null) { onError.accept("пустой снимок"); return; }
                        Bitmap copy = hardware.copy(Bitmap.Config.ARGB_8888, false);
                        hardware.recycle();
                        if (copy == null) { onError.accept("не удалось скопировать буфер"); return; }
                        onReady.accept(copy);
                    } catch (Exception e) { onError.accept(e.getMessage()); }
                    finally {
                        buffer.close();
                        if (floatingPanel != null) floatingPanel.resume(hidden);
                    }
                }
                @Override public void onFailure(int errorCode) {
                    if (floatingPanel != null) floatingPanel.resume(hidden);
                    onError.accept("код Android " + errorCode);
                }
            });
          } catch (Exception e) {
              if (floatingPanel != null) floatingPanel.resume(hidden);
              onError.accept(e.getMessage());
          }
        }, hidden ? 170 : 0);
    }

    private void notifyRunning(String message) {
        Intent intent = new Intent(this, StopReceiver.class);
        PendingIntent stop = PendingIntent.getBroadcast(this, 10, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_media_pause)
                .setContentTitle("RoK Mobile Agent работает")
                .setContentText(message)
                .setOngoing(true)
                .addAction(android.R.drawable.ic_media_pause, "СТОП", stop)
                .build();
        getSystemService(NotificationManager.class).notify(17, notification);
    }
}
