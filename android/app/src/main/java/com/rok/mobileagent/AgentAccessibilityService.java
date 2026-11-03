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
import com.rok.mobileagent.vision.BuildingTitleEvidence;
import com.rok.mobileagent.vision.BuildingTitleGeometry;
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
                            namedBuilding == null ? -1f : namedBuilding.runnerUp,
                            namedBuilding != null && namedBuilding.titleConfirmed,
                            namedBuilding == null ? null : namedBuilding.runnerName);
                    String detail = String.format(java.util.Locale.US,
                            "map %.3f, city %.3f, profile %.3f, building %.3f, dialog %.3f",
                            scoreMap, scoreCity, profileScore, buildingScore, dialogScore);
                    if (namedBuilding != null) {
                        detail += String.format(java.util.Locale.US,
                                ", кандидат %s %.3f, второй %s %.3f, заголовки %.3f / %.3f, уточнение %s",
                                namedBuilding.name, namedBuilding.score,
                                namedBuilding.runnerName == null ? "нет" : namedBuilding.runnerName,
                                namedBuilding.runnerUp, namedBuilding.titleScore,
                                namedBuilding.runnerTitleScore,
                                namedBuilding.titleConfirmed ? "да" : "нет");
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

    /** Include both competing names in diagnostics; aliases of one building never compete. */
    private static final class BuildingMatch {
        final String name, runnerName;
        final float score, runnerUp, titleScore, runnerTitleScore;
        final boolean titleConfirmed;
        BuildingMatch(String name, float score, String runnerName, float runnerUp,
                      float titleScore, float runnerTitleScore, boolean titleConfirmed) {
            this.name=name;
            this.score=score;
            this.runnerName=runnerName;
            this.runnerUp=runnerUp;
            this.titleScore=titleScore;
            this.runnerTitleScore=runnerTitleScore;
            this.titleConfirmed=titleConfirmed;
        }
    }

    /**
     * Identity from deliberately trained, small title samples always outranks
     * full-window scores. Adding another full-window sample must not reorder
     * an already recognised, distinctly titled building.
     */
    private BuildingMatch findNamedBuilding(Bitmap screen) {
        BuildingMatch byTitle=findByTrainedTitles(screen);
        if(byTitle!=null) return byTitle;
        File folder = templateFile("building").getParentFile();
        if (folder == null || !folder.isDirectory()) return null;
        File[] files = folder.listFiles();
        if (files == null) return null;
        java.util.Map<String, BuildingMatch> distinct = new java.util.HashMap<>();
        for (File file : files) {
            if (!file.isFile() || !file.getName().endsWith(".png")) continue;
            String name=file.getName().substring(0,file.getName().length()-4);
            if (name.endsWith("_night") || name.startsWith("id_")
                    || !NamedBuilding.isBuildingName(name)) continue;
            float score = menuScore(screen, name);
            if (score < 0f) continue;
            String key = NamedBuilding.displayName(name);
            BuildingMatch prior = distinct.get(key);
            if (prior == null || score > prior.score) {
                distinct.put(key,new BuildingMatch(name,score,null,-1f,-1f,-1f,false));
            }
        }
        if (distinct.isEmpty()) return null;
        java.util.ArrayList<BuildingMatch> ranking = new java.util.ArrayList<>(distinct.values());
        ranking.sort((a,b) -> Float.compare(b.score,a.score));
        BuildingMatch first=ranking.get(0), second=ranking.size()>1?ranking.get(1):null;
        if (second == null)
            return new BuildingMatch(first.name,first.score,null,-1f,-1f,-1f,false);

        float margin=first.score-second.score;
        if (margin >= NamedBuilding.MIN_MARGIN)
            return new BuildingMatch(first.name,first.score,second.name,second.score,-1f,-1f,false);

        // Only search distinctive title crops when two buildings look almost identical.
        BuildingTitleEvidence.Reading a=titleEvidence(screen,first.name);
        BuildingTitleEvidence.Reading b=titleEvidence(screen,second.name);
        int chosen=BuildingTitleEvidence.winner(a,b);
        float scoreA=a==null?-1f:a.score, scoreB=b==null?-1f:b.score;
        if (chosen==2)
            return new BuildingMatch(second.name,second.score,first.name,first.score,
                    scoreB,scoreA,true);
        return new BuildingMatch(first.name,first.score,second.name,second.score,
                scoreA,scoreB,chosen==1);
    }

    /**
     * Search only the trained identity templates for each catalog entry.
     * The title identity is evaluated independently of shared frame scores.
     * A tied identity does not pick a random winner.
     */
    private BuildingMatch findByTrainedTitles(Bitmap screen) {
        java.util.ArrayList<BuildingMatch> trained=new java.util.ArrayList<>();
        for (BuildingCatalog.Entry entry : BuildingCatalog.entries()) {
            if(!hasTemplateVariant(entry.titleTemplate())) continue;
            BuildingTitleEvidence.Reading evidence=titleEvidence(screen,entry.id);
            if (evidence==null || !evidence.reliable()
                    || evidence.score<.965f) continue;
            trained.add(new BuildingMatch(entry.id,evidence.score,null,-1f,
                    evidence.score,-1f,true));
        }
        if(trained.isEmpty()) return null;
        trained.sort((a,b)->Float.compare(b.score,a.score));
        BuildingMatch first=trained.get(0);
        BuildingMatch second=trained.size()>1?trained.get(1):null;
        if(second==null) return first;
        boolean unique=first.score-second.score>=BuildingTitleEvidence.MIN_TITLE_LEAD;
        return new BuildingMatch(first.name,first.score,second.name,second.score,
                first.score,second.score,unique);
    }

    /** Tries user-trained id_townhall / id_tavern first, then a title crop from the
     * already saved template when its shape supports extracting the heading.
     * The match must occur in the actual top-center menu-title region.
     * A generic full-window score alone is NOT proof of building identity. */
    private BuildingTitleEvidence.Reading titleEvidence(Bitmap screen, String name) {
        String id = name.toLowerCase(java.util.Locale.ROOT);
        if (id.startsWith("building_")) id=id.substring("building_".length());
        if (id.equals("cityhall")) id="townhall";
        boolean explicit=hasTemplateVariant("id_"+id);

        BuildingTitleGeometry.Region roi = BuildingTitleGeometry.screenHeader(
                screen.getWidth(),screen.getHeight());
        if (roi==null) return new BuildingTitleEvidence.Reading(-1f,explicit,false);

        // The bounded region prevents background objects, buttons and the
        // common blue window body from contributing to the title match.
        Bitmap header=Bitmap.createBitmap(screen,roi.left,roi.top,roi.width,roi.height);
        float best=-1f;
        try {
            String[] variants=explicit
                    ? new String[]{"id_"+id,"id_"+id+"_night"}
                    : new String[]{name,name+"_night"};
            for (String variant : variants) {
                File file=templateFile(variant);
                if (!file.isFile()) continue;
                Bitmap original=BitmapFactory.decodeFile(file.getAbsolutePath());
                if (original==null) continue;
                Bitmap title=original;
                try {
                    if (!explicit) {
                        BuildingTitleGeometry.Region prefix =
                                BuildingTitleGeometry.uniqueNameFromFullWindow(
                                        original.getWidth(),original.getHeight(),
                                        screen.getWidth(),screen.getHeight());
                        if (prefix != null) {
                            title=Bitmap.createBitmap(original,prefix.left,prefix.top,
                                    prefix.width,prefix.height);
                        } else if (!BuildingTitleGeometry.isNarrowTitle(
                                original.getWidth(),original.getHeight(),
                                screen.getHeight())) {
                            continue;
                        }
                    }
                    if (title.getWidth()<45 || title.getHeight()<20
                            || title.getWidth()>header.getWidth()
                            || title.getHeight()>header.getHeight()) continue;
                    ScreenMatcher.Result result=ScreenMatcher.locate(header,title,false);
                    if (result!=null && result.score>best) best=result.score;
                } catch (IllegalArgumentException invalidCrop) {
                    android.util.Log.w("RoKAgent","Invalid title template geometry",invalidCrop);
                } finally {
                    if (title!=original) title.recycle();
                    original.recycle();
                }
            }
        } finally {
            header.recycle();
        }
        return new BuildingTitleEvidence.Reading(best,explicit,best>=0f);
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
