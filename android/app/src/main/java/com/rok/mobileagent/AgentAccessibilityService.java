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
import java.util.Map;
import java.util.HashMap;
import com.rok.mobileagent.vision.BuildingTitleEvidence;
import com.rok.mobileagent.vision.BuildingTitleGeometry;
import com.rok.mobileagent.vision.ScreenDecisionEngine;
import com.rok.mobileagent.vision.BuildingVisionEngine;
import com.rok.mobileagent.vision.SceneLighting;
import com.rok.mobileagent.vision.MenuTextOcr;
import com.rok.mobileagent.vision.InfoButtonFinder;
import com.rok.mobileagent.decision.CityProbePlan;
import com.rok.mobileagent.decision.TaskPlanner;
import com.rok.mobileagent.decision.TargetLockGate;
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
    private GameMarkerOverlay gameMarkers;
    private final MarkerTrackingGate markerGate=new MarkerTrackingGate();
    private final BuildingVisionEngine buildingVision=new BuildingVisionEngine();
    private MenuTextOcr menuOcr;
    private InfoButtonFinder infoFinder;
    private CityProbePlan cityProbePlan;
    private boolean cityExplorerBusy, restoreTrackingAfterExplore;
    private boolean explorerFoundTownHall, explorerFoundTavern;
    private long cityExplorerSession;
    private String guidedTarget="townhall";
    private TargetLockGate.Reading guidedTapReading;
    private Bitmap cameraBeforeSwipe;
    private boolean trackingEnabled, markerScanning, markerEditorBusy, editorPanelHidden;
    private boolean cameraSearchBusy;
    private boolean resumeMarkerTrackingAfterSearch;
    private boolean guidedOpenBusy, resumeMarkerTrackingAfterOpen;
    private long guidedOpenSession;
    private long cameraSearchSession;
    private long markerSession=0;
    private static final long MARKER_REFRESH_MS=2400L;
    private final Runnable markerRefresh=new Runnable() {
        @Override public void run() {
            if(!trackingEnabled)return;
            if(!markerScanning && !markerEditorBusy && !cameraSearchBusy && !guidedOpenBusy)scanMarkersNow();
            handler.postDelayed(this,MARKER_REFRESH_MS);
        }
    };

    public static AgentAccessibilityService instance() { return current; }

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        current = this;
        status("Сервис специальных возможностей активен");
        floatingPanel = new FloatingPanel(this);
        gameMarkers = new GameMarkerOverlay(this);
        menuOcr = new MenuTextOcr(this);
        infoFinder = new InfoButtonFinder(this);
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
            if (!onGame() && gameMarkers!=null && !gameMarkers.isEditing()) {
                gameMarkers.removePins();
                markerGate.reset();
            }
        }
    }

    public void setFloatingPanelEnabled(boolean enabled) {
        if (floatingPanel != null) floatingPanel.enable(enabled);
    }

    @Override public void onInterrupt() { stopNow("Прервано системой"); }
    @Override public void onDestroy() {
        disableMarkerTracking();
        buildingVision.reset();
        if(menuOcr!=null)menuOcr.close();
        if (gameMarkers != null) {gameMarkers.remove();gameMarkers=null;}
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

    /** Called from the main Activity: user opens the game during countdown. */
    public void openMarkerEditorAfterLaunch() {
        if(running || markerEditorBusy){status("Сначала останови текущую задачу");return;}
        status("Через 5 секунд открою разметку поверх игры");
        handler.postDelayed(this::openMarkerEditor,5000);
    }

    public void showMarkersAfterLaunch() {
        if(running){status("Сначала останови текущую задачу");return;}
        status("Через 5 секунд включу поиск зданий в игре");
        handler.postDelayed(() -> {
            if(trackingEnabled)scanMarkersNow();
            else toggleMarkerTracking();
        },5000);
    }

    /**
     * Explicitly authorized, bounded pan exploration of the visible city.
     * This is not a navigation guarantee: it never taps an object or purchases.
     */

    /**
     * v0.4 alpha: one explicit, reversible, user-requested tap on the City Hall.
     * Never taps a toolbar, never chooses a paid upgrade, and never claims menu
     * identity without independently trained heading evidence.
     */
    public void openTownHallAfterLaunch() { openBuildingAfterLaunch("townhall"); }

    /** A user-selected building; identity is only confirmed after reading the opened menu. */
    public void openBuildingAfterLaunch(String buildingId) {
        final String id=BuildingCatalog.canonical(buildingId);
        if(!"townhall".equals(id) && !"tavern".equals(id)) {
            status("Проверяемое открытие пока доступно для ратуши и таверны");
            return;
        }
        if(running || cameraSearchBusy || markerEditorBusy || guidedOpenBusy || markerScanning) {
            status("Останови текущую задачу перед открытием здания");return;
        }
        final long ticket=++guidedOpenSession;
        guidedTarget=id;
        guidedTapReading=null;
        status("Через 5 секунд проверю "+BuildingCatalog.get(id).label+". СТОП отменяет касание");
        handler.postDelayed(()->{
            if(ticket!=guidedOpenSession)return;
            if(!onGame()) {status("Открытие отменено: игра не на экране");return;}
            if(BuildingMarkerStore.get(this,id)==null ||
                    !BuildingMarkerStore.sceneFile(this,id).isFile()) {
                status("Сначала добавь здание «"+BuildingCatalog.get(id).label+"» в игре");
                return;
            }
            resumeMarkerTrackingAfterOpen=trackingEnabled;
            if(trackingEnabled)disableMarkerTracking();
            guidedOpenBusy=true;
            guidedOpenFrame(ticket,null);
        },5000);
    }

    /** Independently validates a manually opened building menu, without any tap. */
    public void inspectOpenMenuAfterLaunch() {
        if(running || cameraSearchBusy || guidedOpenBusy || markerEditorBusy) {
            status("Сначала останови текущую задачу");return;
        }
        final int request=++token;
        status("Через 5 секунд прочитаю открытое меню. Открой здание в игре");
        handler.postDelayed(()->{
            if(request!=token || !onGame())return;
            grabScreen(bitmap->new Thread(()->{
                MenuTextOcr.Reading read=null;
                try {if(menuOcr!=null)read=menuOcr.identify(bitmap);}
                catch(RuntimeException error){Log.w("RoKOCR","Manual menu check failed",error);}
                finally {bitmap.recycle();}
                final MenuTextOcr.Reading result=read;
                handler.post(()->{
                    if(request!=token || !onGame())return;
                    if(result==null)status("OCR: название не подтверждено. Открой полное меню здания");
                    else status("OCR подтвердил: "+BuildingCatalog.get(result.id).label+
                            " (качество текста "+result.confidence+"%). Касаний не было");
                });
            },"RoK-ocr-menu-inspection").start(),
            error->status("Не удалось получить снимок меню: "+error));
        },5000);
    }

    private boolean guidedOpenActive(long ticket) {
        return guidedOpenBusy && ticket==guidedOpenSession && onGame() &&
                !running && !markerEditorBusy && !cameraSearchBusy;
    }

    private void finishGuidedOpen(long ticket,String message) {
        if(ticket!=guidedOpenSession)return;
        guidedOpenBusy=false;
        boolean restore=resumeMarkerTrackingAfterOpen;
        resumeMarkerTrackingAfterOpen=false;
        if(restore && onGame() && !trackingEnabled)toggleMarkerTracking();
        status(message);
    }

    private void guidedOpenFrame(long ticket,TargetLockGate.Reading previous) {
        if(!guidedOpenActive(ticket))return;
        grabScreen(bitmap->{
            if(!guidedOpenActive(ticket)){bitmap.recycle();return;}
            final int imageWidth=bitmap.getWidth(),imageHeight=bitmap.getHeight();
            final long capturedAt=android.os.SystemClock.elapsedRealtime();
            final String target=guidedTarget;
            new Thread(()->{
                TargetLockGate.Reading current=null;
                try {
                    BuildingMarkerStore.Marker marker=BuildingMarkerStore.get(this,target);
                    if(marker!=null) {
                        BuildingVisionEngine.Frame live=buildingVision.prepare(bitmap);
                        if(live!=null)try {
                            BuildingVisionEngine.Observation observation=buildingVision.locateAcrossViews(
                                    live,marker,SceneVariantStore.views(this,target),
                                    BuildingMarkerStore.imageFile(this,target));
                            if(observation!=null)current=new TargetLockGate.Reading(
                                observation.x,observation.y,observation.confidence,
                                observation.inliers,observation.scene,capturedAt);
                        } finally {live.close();}
                    }
                } catch(Exception error) {
                    Log.w("RoKAgent","Guided hall search failed",error);
                } finally {bitmap.recycle();}
                final TargetLockGate.Reading found=current;
                handler.post(()->{
                    if(!guidedOpenActive(ticket))return;
                    if(found==null) {
                        finishGuidedOpen(ticket,"Здание не обнаружено по геометрии — касаний не было");
                        return;
                    }
                    if(previous==null) {
                        status("Здание найдено по изображению. Проверяю вторым кадром");
                        handler.postDelayed(()->guidedOpenFrame(ticket,found),850);
                        return;
                    }
                    TargetLockGate.Decision decision=TargetLockGate.mayTap(
                            previous,found,onGame());
                    if(!decision.allowed) {
                        finishGuidedOpen(ticket,"Касание отменено: "+decision.reason);
                        return;
                    }
                    int x=Math.round(found.x*imageWidth),y=Math.round(found.y*imageHeight);
                    // A click is allowed only on the same display geometry as the capture.
                    if(Math.abs(imageWidth-getResources().getDisplayMetrics().widthPixels)>4 ||
                            Math.abs(imageHeight-getResources().getDisplayMetrics().heightPixels)>4) {
                        finishGuidedOpen(ticket,"Геометрия экрана изменилась — касание отменено");
                        return;
                    }
                    guidedTapReading=found;
                    Path path=new Path();path.moveTo(x,y);
                    GestureDescription tap=new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(path,0,90))
                            .build();
                    // Never let a movable overlay intercept a real game gesture.
                    final boolean hiddenPanel=floatingPanel!=null&&floatingPanel.suspend();
                    final boolean hiddenPins=gameMarkers!=null&&gameMarkers.suspendPins();
                    boolean dispatched=dispatchGesture(tap,new GestureResultCallback(){
                        private void restore() {
                            if(floatingPanel!=null)floatingPanel.resume(hiddenPanel);
                            if(gameMarkers!=null)gameMarkers.resumePins(hiddenPins);
                        }
                        @Override public void onCompleted(GestureDescription description) {
                            restore();
                            if(!guidedOpenActive(ticket))return;
                            status("Касание выполнено. Проверяю имя здания через OCR…");
                            handler.postDelayed(()->guidedVerifyMenu(ticket),1600);
                        }
                        @Override public void onCancelled(GestureDescription description) {
                            restore();
                            if(guidedOpenActive(ticket))
                                finishGuidedOpen(ticket,"Android отменил касание здания");
                        }
                    },handler);
                    if(!dispatched) {
                        if(floatingPanel!=null)floatingPanel.resume(hiddenPanel);
                        if(gameMarkers!=null)gameMarkers.resumePins(hiddenPins);
                        finishGuidedOpen(ticket,"Android не разрешил касание");
                    }
                });
            },"RoK-guided-townhall").start();
        },error->{
            if(guidedOpenActive(ticket))
                finishGuidedOpen(ticket,"Снимок не получен: "+error);
        });
    }

    private void guidedVerifyMenu(long ticket) {
        if(!guidedOpenActive(ticket))return;
        grabScreen(bitmap->{
            new Thread(()->{
                String result;
                try {
                    MenuTextOcr.Reading read=menuOcr==null?null:menuOcr.identify(bitmap);
                    if(read!=null) {
                        String actual=read.id;
                        TargetLockGate.Reading at=guidedTapReading;
                        if(at!=null)ConfirmedBuildingStore.record(this,actual,at.x,at.y,
                                bitmap.getWidth(),bitmap.getHeight());
                        if(actual.equals(guidedTarget)) {
                            result="Подтверждено по тексту меню: "+
                                    BuildingCatalog.get(actual).label+" (OCR "+read.confidence+"%)";
                        } else {
                            result="Открыто ДРУГОЕ здание: "+BuildingCatalog.get(actual).label+
                                    ". Ожидалось: "+BuildingCatalog.get(guidedTarget).label;
                        }
                    } else {
                        // Never claim success from visual similarity alone.
                        result="Касание выполнено, но OCR не подтвердил название здания. " +
                                "Открой полное меню и проверь его через кнопку OCR";
                    }
                } catch(Exception error) {
                    Log.w("RoKAgent","Cannot verify opened building",error);
                    result="Касание выполнено, но OCR завершился ошибкой";
                } finally {bitmap.recycle();}
                final String message=result;
                handler.post(()->{
                    if(guidedOpenActive(ticket))finishGuidedOpen(ticket,message);
                });
            },"RoK-guided-townhall-verify").start();
        },error->{
            if(guidedOpenActive(ticket))
                finishGuidedOpen(ticket,"Касание выполнено, но снимок меню не получен");
        });
    }

    /**
     * Port of the open-source RoK building discovery workflow:
     * grid tap -> inspect possible Info button -> open detail -> OCR title ->
     * save verified historical position -> return to city -> repeat.
     *
     * No scene templates are required, no purchases or upgrades are pressed.
     * Stops after at most 20 probe taps; never pans or changes the city zoom.
     * Callback/session guards make the user STOP action authoritative.
     */
    public void startCityExplorerAfterLaunch() {
        if(running || markerEditorBusy || markerScanning || guidedOpenBusy ||
                cameraSearchBusy || cityExplorerBusy) {
            status("Заверши текущую операцию перед исследованием города");
            return;
        }
        final long session=++cityExplorerSession;
        status("Исследование запустится через 5 секунд. Открой город; СТОП отменяет");
        handler.postDelayed(()->{
            if(session!=cityExplorerSession)return;
            if(!onGame()){status("Исследование отменено: город не открыт");return;}
            cityProbePlan=new CityProbePlan();
            explorerFoundTownHall=false;explorerFoundTavern=false;
            restoreTrackingAfterExplore=trackingEnabled;
            if(trackingEnabled)disableMarkerTracking();
            cityExplorerBusy=true;
            getSharedPreferences("agent",MODE_PRIVATE).edit()
                    .putString("explorer_events","").apply();
            explorerLog("Начало","20 проверок, только игровая область");
            explorerNext(session);
        },5000);
    }

    private boolean explorerActive(long session) {
        return cityExplorerBusy && session==cityExplorerSession && onGame()
                && !running && !markerEditorBusy && !guidedOpenBusy &&
                !cameraSearchBusy;
    }

    private void explorerLog(String state,String details) {
        android.content.SharedPreferences prefs=getSharedPreferences("agent",MODE_PRIVATE);
        String previous=prefs.getString("explorer_events","");
        String journal=EventJournal.append(previous,System.currentTimeMillis(),state,details);
        prefs.edit().putString("explorer_events",journal).apply();
        Log.i("RoKExplorer",state+": "+details);
    }

    private void finishExplorer(long session,String message) {
        if(session!=cityExplorerSession)return;
        cityExplorerBusy=false;
        cityProbePlan=null;
        boolean restore=restoreTrackingAfterExplore;
        restoreTrackingAfterExplore=false;
        explorerLog("Итог",message);
        if(restore && onGame() && !trackingEnabled)toggleMarkerTracking();
        status(message);
    }

    private void explorerNext(long session) {
        if(!explorerActive(session))return;
        if(explorerFoundTownHall && explorerFoundTavern) {
            finishExplorer(session,"Исследование завершено: подтверждены ратуша и таверна");
            return;
        }
        if(cityProbePlan==null){finishExplorer(session,"Нет плана поиска");return;}
        final CityProbePlan.Point point=cityProbePlan.next();
        if(point==null) {
            finishExplorer(session,"Исследование окончено: ратуша "+
                    (explorerFoundTownHall?"подтверждена":"не найдена")+
                    ", таверна "+(explorerFoundTavern?"подтверждена":"не найдена")+
                    ". Подробности в журнале поиска");
            return;
        }
        int w=getResources().getDisplayMetrics().widthPixels;
        int h=getResources().getDisplayMetrics().heightPixels;
        if(w<450 || h<250){finishExplorer(session,"Необычная геометрия экрана");return;}
        final int x=Math.round(w*point.x), y=Math.round(h*point.y);
        status("Исследование "+point.index+"/"+point.total+
                ": проверяю объект ("+x+","+y+")");
        explorerTap(session,x,y,()->handler.postDelayed(
                ()->explorerInspect(session,point,x,y),850));
    }

    /** Tap at one bounded city or recognized info-button location only. */
    private void explorerTap(long session,int x,int y,Runnable after) {
        if(!explorerActive(session))return;
        int w=getResources().getDisplayMetrics().widthPixels,
            h=getResources().getDisplayMetrics().heightPixels;
        if(x<w*.14f||x>w*.87f||y<h*.16f||y>h*.84f) {
            finishExplorer(session,"Касание за пределами игровой области заблокировано");
            return;
        }
        Path path=new Path();path.moveTo(x,y);
        GestureDescription tap=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,85)).build();
        boolean panelHidden=floatingPanel!=null&&floatingPanel.suspend();
        boolean pinsHidden=gameMarkers!=null&&gameMarkers.suspendPins();
        GestureResultCallback callback=new GestureResultCallback() {
            private void restore() {
                if(floatingPanel!=null)floatingPanel.resume(panelHidden);
                if(gameMarkers!=null)gameMarkers.resumePins(pinsHidden);
            }
            @Override public void onCompleted(GestureDescription description) {
                restore();
                if(explorerActive(session))after.run();
            }
            @Override public void onCancelled(GestureDescription description) {
                restore();
                if(explorerActive(session))
                    finishExplorer(session,"Android отменил касание во время поиска");
            }
        };
        if(!dispatchGesture(tap,callback,handler)) {
            if(floatingPanel!=null)floatingPanel.resume(panelHidden);
            if(gameMarkers!=null)gameMarkers.resumePins(pinsHidden);
            finishExplorer(session,"Android не разрешил касание во время поиска");
        }
    }

    private void explorerInspect(long session,CityProbePlan.Point point,int x,int y) {
        if(!explorerActive(session))return;
        grabScreen(bitmap->{
            new Thread(()->{
                MenuTextOcr.Reading direct=null;
                InfoButtonFinder.Hit info=null;
                try {
                    direct=menuOcr==null?null:menuOcr.identifyQuick(bitmap);
                    if(direct==null && infoFinder!=null)info=infoFinder.find(bitmap,x,y);
                } catch(Exception err) {
                    Log.w("RoKExplorer","Inspect after tap failed",err);
                } finally {bitmap.recycle();}
                final MenuTextOcr.Reading heading=direct;
                final InfoButtonFinder.Hit action=info;
                handler.post(()->{
                    if(!explorerActive(session))return;
                    if(heading!=null) {
                        explorerLog("Меню",point.index+": заголовок "+heading.id);
                        explorerConfirm(session,point,heading.id);
                    } else if(action!=null) {
                        explorerLog("Кнопка сведений",point.index+": оценка "+
                                String.format(java.util.Locale.US,"%.3f",action.score));
                        explorerTap(session,action.x,action.y,
                                ()->handler.postDelayed(()->
                                    explorerReadDetail(session,point),1050));
                    } else {
                        explorerLog("Пропуск",point.index+
                                ": нет заголовка и кнопки сведений");
                        explorerClearSelection(session,()->handler.postDelayed(
                                ()->explorerNext(session),350));
                    }
                });
            },"RoK-explorer-inspect").start();
        },error->{
            if(explorerActive(session))
                finishExplorer(session,"Не удалось проверить выбранный объект: "+error);
        });
    }

    private void explorerReadDetail(long session,CityProbePlan.Point point) {
        if(!explorerActive(session))return;
        grabScreen(bitmap->new Thread(()->{
            MenuTextOcr.Reading read=null;
            try {read=menuOcr==null?null:menuOcr.identify(bitmap);}
            catch(Exception error){Log.w("RoKExplorer","Info panel OCR failed",error);}
            finally {bitmap.recycle();}
            final MenuTextOcr.Reading reading=read;
            handler.post(()->{
                if(!explorerActive(session))return;
                if(reading==null) {
                    explorerLog("Нет названия",point.index+": сведений недостаточно");
                    explorerCloseDetail(session,null);
                } else {
                    explorerLog("Название",point.index+": "+reading.id+
                            ", OCR "+reading.confidence);
                    explorerConfirm(session,point,reading.id);
                }
            });
        },"RoK-explorer-read").start(),error->{
            if(explorerActive(session))
                finishExplorer(session,"Не удалось прочитать окно сведений: "+error);
        });
    }

    /** Double read from independent captures before committing identity. */
    private void explorerConfirm(long session,CityProbePlan.Point point,String firstId) {
        if(!explorerActive(session))return;
        handler.postDelayed(()->{
            if(!explorerActive(session))return;
            grabScreen(bitmap->new Thread(()->{
                MenuTextOcr.Reading read=null;
                int width=bitmap.getWidth(),height=bitmap.getHeight();
                try {read=menuOcr==null?null:menuOcr.identify(bitmap);}
                catch(Exception error){Log.w("RoKExplorer","Independent OCR failed",error);}
                finally {bitmap.recycle();}
                final MenuTextOcr.Reading second=read;
                handler.post(()->{
                    if(!explorerActive(session))return;
                    if(second==null||!firstId.equals(second.id)) {
                        explorerLog("Сомнение",point.index+": название не подтвердилось");
                        explorerCloseDetail(session,null);
                        return;
                    }
                    if(!"townhall".equals(firstId)&&!"tavern".equals(firstId)) {
                        explorerCloseDetail(session,null);
                        return;
                    }
                    ConfirmedBuildingStore.record(this,firstId,point.x,point.y,width,height);
                    if("townhall".equals(firstId))explorerFoundTownHall=true;
                    if("tavern".equals(firstId))explorerFoundTavern=true;
                    explorerLog("Подтверждено",point.index+": "+
                            BuildingCatalog.get(firstId).label+
                            "; координата наблюдения "+point.x+","+point.y);
                    status("Подтверждено по названию: "+BuildingCatalog.get(firstId).label);
                    explorerCloseDetail(session,firstId);
                });
            },"RoK-explorer-confirm").start(),error->{
                if(explorerActive(session))
                    finishExplorer(session,"Повторное чтение не удалось: "+error);
            });
        },550);
    }

    /**
     * Ported cleanup step from LocateBuildings.py: deselect at a neutral city
     * position before probing another building. Unlike sending Android BACK
     * blindly, this keeps the game in the foreground when no modal is open.
     */
    private void explorerClearSelection(long session,Runnable next) {
        if(!explorerActive(session))return;
        int w=getResources().getDisplayMetrics().widthPixels;
        int h=getResources().getDisplayMetrics().heightPixels;
        explorerTap(session,Math.round(w*.81f),Math.round(h*.72f),next);
    }

    private void explorerCloseDetail(long session,String openedId) {
        explorerClearSelection(session,()->handler.postDelayed(
                ()->explorerCheckReturn(session,openedId,false),750));
    }

    private void explorerCheckReturn(long session,String openedId,boolean backAttempted) {
        if(!explorerActive(session))return;
        grabScreen(bitmap->new Thread(()->{
            MenuTextOcr.Reading read=null;
            try {read=menuOcr==null?null:menuOcr.identify(bitmap);}
            catch(Exception error){Log.w("RoKExplorer","Cannot verify return to city",error);}
            finally {bitmap.recycle();}
            final MenuTextOcr.Reading stillOpen=read;
            handler.post(()->{
                if(!explorerActive(session))return;
                if(stillOpen!=null && (openedId==null ||
                                      stillOpen.id.equals(openedId))) {
                    if(backAttempted) {
                        finishExplorer(session,"Меню здания не закрылось — поиск остановлен");
                    } else if(!performGlobalAction(GLOBAL_ACTION_BACK)) {
                        finishExplorer(session,"Android не смог закрыть меню — поиск остановлен");
                    } else {
                        handler.postDelayed(()->
                                explorerCheckReturn(session,openedId,true),850);
                    }
                } else {
                    handler.postDelayed(()->explorerNext(session),350);
                }
            });
        },"RoK-explorer-return").start(),error->{
            if(explorerActive(session))
                finishExplorer(session,"Не удалось проверить возвращение в город");
        });
    }

    public void findBuildingWithCameraAfterLaunch(String id) {
        String canonical=BuildingCatalog.canonical(id);
        if(canonical==null) {status("Неизвестное здание");return;}
        if(running || cameraSearchBusy || markerEditorBusy || guidedOpenBusy) {
            status("Сначала останови текущую задачу");return;
        }
        final long ticket=++cameraSearchSession;
        if(cameraBeforeSwipe!=null){cameraBeforeSwipe.recycle();cameraBeforeSwipe=null;}
        status("Поиск "+BuildingCatalog.get(canonical).label+": открой город");
        handler.postDelayed(()->{
            if(ticket!=cameraSearchSession)return;
            if(!onGame()){status("Поиск отменён: игра не открыта");return;}
            if(BuildingMarkerStore.get(this,canonical)==null) {
                status("Для выбранного здания нет метки. Сначала добавь её.");return;
            }
            resumeMarkerTrackingAfterSearch=trackingEnabled;
            if(trackingEnabled)disableMarkerTracking();
            cameraSearchBusy=true;
            status("Поиск: проверяю город перед перемещением");
            cameraSearchFrame(canonical,ticket,0,null);
        },5000);
    }

    private boolean searchActive(long ticket) {
        return cameraSearchBusy && ticket==cameraSearchSession && onGame()
                && !running && !markerEditorBusy;
    }
    private void finishCameraSearch(long ticket,String message) {
        if(ticket!=cameraSearchSession)return;
        cameraSearchBusy=false;
        if(cameraBeforeSwipe!=null){cameraBeforeSwipe.recycle();cameraBeforeSwipe=null;}
        boolean restore=resumeMarkerTrackingAfterSearch || message.startsWith("Найдено:");
        resumeMarkerTrackingAfterSearch=false;
        if(restore && onGame() && !trackingEnabled)toggleMarkerTracking();
        status(message);
    }

    private void cameraSearchFrame(String id,long ticket,int shifts,
                    MarkerTrackingGate.Candidate first) {
        if(!searchActive(ticket))return;
        BuildingMarkerStore.Marker saved=BuildingMarkerStore.get(this,id);
        if(saved==null){finishCameraSearch(ticket,"Образец здания удалён");return;}
        grabScreen(bitmap->{
            final Bitmap before=cameraBeforeSwipe;
            cameraBeforeSwipe=null;
            new Thread(()->{
                MarkerTrackingGate.Candidate found=null;
                BuildingVisionEngine.Motion movement=null;
                Bitmap snapshot=null;
                try {
                    BuildingVisionEngine.Frame frame=buildingVision.prepare(bitmap);
                    if(frame!=null) {
                        try {
                            BuildingVisionEngine.Observation hit=buildingVision.locateAcrossViews(
                                frame,saved,SceneVariantStore.views(this,id),
                                BuildingMarkerStore.imageFile(this,id));
                            if(hit!=null)found=new MarkerTrackingGate.Candidate(
                                id,hit.x,hit.y,hit.confidence);
                        } finally {frame.close();}
                    }
                    if(before!=null)movement=buildingVision.estimateMotion(before,bitmap);
                    int w=Math.min(960,bitmap.getWidth());
                    int h=Math.max(1,Math.round(bitmap.getHeight()*w/(float)bitmap.getWidth()));
                    snapshot=(w==bitmap.getWidth()&&h==bitmap.getHeight())
                        ?bitmap.copy(Bitmap.Config.ARGB_8888,false)
                        :Bitmap.createScaledBitmap(bitmap,w,h,true);
                } catch(RuntimeException error) {
                    Log.w("RoKVision","Camera search failed",error);
                } finally {
                    if(before!=null)before.recycle();
                    bitmap.recycle();
                }
                final MarkerTrackingGate.Candidate candidate=found;
                final BuildingVisionEngine.Motion motion=movement;
                final Bitmap retained=snapshot;
                handler.post(()->{
                    if(!searchActive(ticket)) {
                        if(retained!=null)retained.recycle();
                        return;
                    }
                    if(before!=null && (motion==null||!motion.verified||
                            motion.pixelDistance<12f)) {
                        if(retained!=null)retained.recycle();
                        finishCameraSearch(ticket,motion!=null&&motion.verified
                            ?"Камера не сдвинулась: поиск остановлен"
                            :"Движение камеры не подтверждено по кадрам");
                        return;
                    }
                    if(candidate!=null) {
                        if(first!=null&&Math.abs(candidate.x-first.x)<=.035f
                                &&Math.abs(candidate.y-first.y)<=.05f) {
                            if(retained!=null)retained.recycle();
                            BuildingCatalog.Entry entry=BuildingCatalog.get(id);
                            finishCameraSearch(ticket,"Найдено: "+entry.label+
                                " (геометрия "+String.format(java.util.Locale.US,
                                    "%.3f",candidate.score)+")");
                            if(gameMarkers!=null) {
                                java.util.ArrayList<GameMarkerOverlay.Pin> pins=
                                    new java.util.ArrayList<>();
                                pins.add(new GameMarkerOverlay.Pin(id,entry.icon,
                                        candidate.x,candidate.y));
                                gameMarkers.setPins(pins);
                            }
                            return;
                        }
                        if(first==null) {
                            if(retained!=null)retained.recycle();
                            status("Геометрия совпала. Проверяю вторым кадром…");
                            handler.postDelayed(()->cameraSearchFrame(
                                id,ticket,shifts,candidate),1100);
                            return;
                        }
                    }
                    if(shifts>=4) {
                        if(retained!=null)retained.recycle();
                        finishCameraSearch(ticket,"Здание не найдено после "
                            +shifts+" проверенных сдвигов");
                        return;
                    }
                    if(retained==null) {
                        finishCameraSearch(ticket,"Невозможно сохранить кадр проверки");
                        return;
                    }
                    cameraBeforeSwipe=retained;
                    status("Поиск "+(shifts+1)+"/4: смещаю и проверяю камеру");
                    swipeCameraAndContinue(id,ticket,shifts);
                });
            },"RoK-vision-camera-search").start();
        },error->{
            if(searchActive(ticket))finishCameraSearch(ticket,
                    "Не удалось получить кадр: "+error);
        });
    }

    private void swipeCameraAndContinue(String id,long ticket,int index) {
        if(!searchActive(ticket))return;
        int width=getResources().getDisplayMetrics().widthPixels;
        int height=getResources().getDisplayMetrics().heightPixels;
        if(width<450||height<250) {
            finishCameraSearch(ticket,"Неожиданный размер экрана");return;
        }
        // Traverse neighboring camera positions; never touch the game's UI edges.
        float[][] offsets={{-.19f,0f},{0f,-.18f},{.19f,0f},{0f,.18f}};
        float dx=offsets[index][0],dy=offsets[index][1];
        float cx=width*.62f, cy=height*.55f;
        Path path=new Path();
        path.moveTo(cx,cy);
        path.lineTo(cx+width*dx,cy+height*dy);
        GestureDescription gesture=new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path,0,460))
                .build();
        boolean ok=dispatchGesture(gesture,new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription description) {
                if(!searchActive(ticket))return;
                handler.postDelayed(()->cameraSearchFrame(id,ticket,index+1,null),1050);
            }
            @Override public void onCancelled(GestureDescription description) {
                finishCameraSearch(ticket,"Движение камеры отменено системой");
            }
        },handler);
        if(!ok)finishCameraSearch(ticket,"Android не разрешил перемещение камеры");
    }

    public boolean isMarkerTrackingEnabled() {return trackingEnabled;}

    /** One action from the floating panel: freeze a live game frame for marking. */
    public void openMarkerEditor() {
        if(running || markerEditorBusy || markerScanning) {
            status("Редактор недоступен, пока выполняется другая задача");return;
        }
        if(!onGame()) {status("Открой город в Rise of Kingdoms");return;}
        markerEditorBusy=true;
        if(gameMarkers!=null)gameMarkers.removePins();
        status("Открываю редактор зданий поверх игры");
        grabScreen(bitmap -> {
            if(!onGame() || gameMarkers==null) {
                bitmap.recycle();markerEditorBusy=false;
                status("Открой Rise of Kingdoms и повтори");return;
            }
            editorPanelHidden=floatingPanel!=null && floatingPanel.suspend();
            String id=getSharedPreferences("agent",MODE_PRIVATE)
                    .getString("selected_building","townhall");
            try {
                gameMarkers.showEditor(bitmap,id,new GameMarkerOverlay.Placement(){
                    @Override public void save(String buildingId,int x,int y,Bitmap image) {
                        saveInGameMarker(buildingId,x,y,image);
                    }
                    @Override public void cancel() {
                        finishMarkerEditor("Разметка отменена");
                    }
                });
                status("Выбери здание и нажми на него на замороженном игровом кадре");
            } catch (RuntimeException error) {
                if(!bitmap.isRecycled())bitmap.recycle();
                finishMarkerEditor("Не удалось открыть редактор");
            }
        },error->{
            markerEditorBusy=false;
            status("Ошибка снимка: "+error);
        });
    }

    private void saveInGameMarker(String id,int x,int y,Bitmap source) {
        BuildingCatalog.Entry entry=BuildingCatalog.get(id);
        if(entry==null || source==null || source.isRecycled()){
            finishMarkerEditor("Здание не выбрано");return;
        }
        MarkerGeometry.Box bounds=MarkerGeometry.anchorCrop(
                source.getWidth(),source.getHeight(),x,y);
        if(bounds==null){finishMarkerEditor("Недопустимая область метки");return;}
        Bitmap crop=null;
        try {
            File file=BuildingMarkerStore.imageFile(this,id);
            File parent=file.getParentFile();
            if(!parent.exists()&&!parent.mkdirs())
                throw new java.io.IOException("Нет папки для изображения");
            crop=Bitmap.createBitmap(source,bounds.left,bounds.top,bounds.width,bounds.height);
            try(FileOutputStream output=new FileOutputStream(file)) {
                if(!crop.compress(Bitmap.CompressFormat.PNG,100,output))
                    throw new java.io.IOException("Не удалось сохранить изображение");
            }
            // A user re-marking this building adds an alternate scale/lighting view.
            SceneVariantStore.archiveBeforeReplace(this,id);
            // Keep per-building scenery, even after latest.png changes.
            try(FileOutputStream output=new FileOutputStream(
                    BuildingMarkerStore.sceneFile(this,id))) {
                if(!source.compress(Bitmap.CompressFormat.PNG,100,output))
                    throw new java.io.IOException("Не удалось сохранить карту сцены");
            }
            buildingVision.reset();
            // Retain compatibility with the existing offline editor.
            try(FileOutputStream output=new FileOutputStream(screenshotFile())){
                source.compress(Bitmap.CompressFormat.PNG,100,output);
            }
            BuildingMarkerStore.save(this,id,x,y,source.getWidth(),source.getHeight(),
                    screenshotFile().lastModified());
            getSharedPreferences("agent",MODE_PRIVATE).edit()
                    .putString("selected_building",id).apply();
            finishMarkerEditor(entry.icon+" "+entry.label+": метка сохранена");
        } catch(Exception ex) {
            finishMarkerEditor("Ошибка сохранения: "+ex.getMessage());
        } finally {
            if(crop!=null)crop.recycle();
        }
    }

    private void finishMarkerEditor(String message) {
        if(gameMarkers!=null)gameMarkers.closeEditor();
        if(floatingPanel!=null)floatingPanel.resume(editorPanelHidden);
        editorPanelHidden=false;
        markerEditorBusy=false;
        markerGate.reset();
        status(message);
        if(trackingEnabled)scanMarkersNow();
    }

    public void toggleMarkerTracking() {
        if(guidedOpenBusy){status("Дождись завершения проверки ратуши или нажми СТОП");return;}
        if(trackingEnabled){disableMarkerTracking();status("Отображение найденных зданий выключено");}
        else {
            if(!onGame()){status("Сначала открой Rise of Kingdoms");return;}
            trackingEnabled=true;
            markerGate.reset();
            markerSession++;
            handler.removeCallbacks(markerRefresh);
            handler.post(markerRefresh);
            status("Поиск зданий включён: метки появятся после двух проверок");
        }
    }

    private void disableMarkerTracking() {
        trackingEnabled=false;
        markerSession++;
        handler.removeCallbacks(markerRefresh);
        markerGate.reset();
        if(gameMarkers!=null)gameMarkers.removePins();
    }

    /** Read-only geometric building recognition. Never taps or moves the game. */
    public void scanMarkersNow() {
        if(!trackingEnabled||markerScanning||markerEditorBusy||cameraSearchBusy||guidedOpenBusy||running)return;
        if(!onGame()) {
            if(gameMarkers!=null)gameMarkers.removePins();
            markerGate.reset();return;
        }
        List<BuildingMarkerStore.Marker> refs=BuildingMarkerStore.all(this);
        if(refs.isEmpty()) {
            if(gameMarkers!=null)gameMarkers.removePins();
            status("Нет меток: добавь здание через кнопку «＋ Здание»");
            return;
        }
        final long session=markerSession;
        markerScanning=true;
        // Keep the previous pins only until this fresh geometric scan completes.
        // Screenshot capture itself temporarily hides the overlays.
        grabScreen(bitmap->{
            new Thread(()->{
                List<MarkerTrackingGate.Candidate> candidates=new ArrayList<>();
                StringBuilder diagnostic=new StringBuilder();
                SceneLighting.Phase phase=SceneLighting.Phase.UNKNOWN;
                try {
                    int[] pixels=new int[bitmap.getWidth()*bitmap.getHeight()];
                    bitmap.getPixels(pixels,0,bitmap.getWidth(),0,0,
                        bitmap.getWidth(),bitmap.getHeight());
                    phase=SceneLighting.classify(pixels,bitmap.getWidth(),bitmap.getHeight());
                    BuildingVisionEngine.Frame frame=buildingVision.prepare(bitmap);
                    if(frame!=null) {
                        try {
                            for(BuildingMarkerStore.Marker ref:refs) {
                                if(session!=markerSession)break;
                                BuildingVisionEngine.Observation hit=buildingVision.locateAcrossViews(
                                    frame,ref,SceneVariantStore.views(this,ref.id),
                                    BuildingMarkerStore.imageFile(this,ref.id));
                                if(diagnostic.length()>0)diagnostic.append("; ");
                                BuildingCatalog.Entry entry=BuildingCatalog.get(ref.id);
                                diagnostic.append(entry!=null?entry.label:ref.id);
                                diagnostic.append(" ");
                                diagnostic.append(hit==null?"—":String.format(
                                    java.util.Locale.US,"%s %.3f (%d)",
                                    hit.scene?"сцена":"объект",hit.confidence,hit.inliers));
                                if(hit!=null)candidates.add(
                                    new MarkerTrackingGate.Candidate(ref.id,
                                            hit.x,hit.y,hit.confidence));
                            }
                        } finally {frame.close();}
                    } else diagnostic.append("OpenCV недоступен");
                } catch(Exception error) {
                    Log.w("RoKVision","Building scan failed",error);
                } finally {bitmap.recycle();}
                final SceneLighting.Phase light=phase;
                handler.post(()->{
                    markerScanning=false;
                    if(!trackingEnabled||session!=markerSession||!onGame()
                            ||gameMarkers==null)return;
                    List<MarkerTrackingGate.Candidate> verified=markerGate.accept(candidates);
                    List<GameMarkerOverlay.Pin> pins=new ArrayList<>();
                    for(MarkerTrackingGate.Candidate hit:verified) {
                        BuildingCatalog.Entry entry=BuildingCatalog.get(hit.id);
                        if(entry!=null)pins.add(new GameMarkerOverlay.Pin(
                                    entry.id,entry.icon,hit.x,hit.y));
                    }
                    gameMarkers.setPins(pins);
                    status("Найдено зданий: "+pins.size()+" / "+refs.size()
                            +"; освещение: "+light+"; геометрия: "+diagnostic);
                });
            },"RoK-vision-markers").start();
        },error->{
            markerScanning=false;markerGate.reset();
            if(gameMarkers!=null)gameMarkers.removePins();
            status("Не удалось проверить метки: "+error);
        });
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
        cameraSearchSession++;
        cameraSearchBusy=false;
        resumeMarkerTrackingAfterSearch=false;
        guidedOpenSession++;
        guidedOpenBusy=false;
        cityExplorerSession++;
        cityExplorerBusy=false;
        cityProbePlan=null;
        restoreTrackingAfterExplore=false;
        guidedTapReading=null;
        resumeMarkerTrackingAfterOpen=false;
        if(cameraBeforeSwipe!=null){cameraBeforeSwipe.recycle();cameraBeforeSwipe=null;}
        if(markerEditorBusy)finishMarkerEditor("Разметка остановлена");
        if(trackingEnabled)disableMarkerTracking();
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
        final boolean pinsHidden = gameMarkers != null && gameMarkers.suspendPins();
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
                        if (gameMarkers != null) gameMarkers.resumePins(pinsHidden);
                    }
                }
                @Override public void onFailure(int errorCode) {
                    if (floatingPanel != null) floatingPanel.resume(hidden);
                    if (gameMarkers != null) gameMarkers.resumePins(pinsHidden);
                    onError.accept("код Android " + errorCode);
                }
            });
          } catch (Exception e) {
              if (floatingPanel != null) floatingPanel.resume(hidden);
              if (gameMarkers != null) gameMarkers.resumePins(pinsHidden);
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
