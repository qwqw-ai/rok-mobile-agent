package com.rok.mobileagent;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.rok.mobileagent.vision.BuildingVisionEngine;

/** Simple on-device workflow: enable access, grab screen, select a template, run bounded sequence. */
public final class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshTask = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1500);
        }
    };
    private TextView statusView;
    private TextView screenView;
    private TextView recommendationView;
    private TextView diagnosticView;
    private TextView templateList;
    private TextView catalogSelectionView;
    private TextView markerStatusView;
    private TextView referenceCaption;
    private ImageView referenceImage;
    private LinearLayout toolsContainer;
    private final LinearLayout[] navPages=new LinearLayout[4];
    private final Button[] navTabs=new Button[4];
    private TextView mapStatusView;
    private TextView explorerReportView;
    private ScrollView contentScroll;
    private String lastPreviewId;
    private long lastPreviewModified=-1;
    private Bitmap lastPreviewBitmap;
    private boolean technicalDetailsVisible;
    private String markerVerificationMessage;
    private long markerVerificationScreenshotMtime=-1;
    private String selectedBuildingId = "townhall";
    private RegionSelectorView cropView;
    private EditText nameField;
    private EditText stepsField;
    private long loadedScreenshotMtime = -1;
    private Bitmap lastImage;

    private int dp(int size) { return (int) (getResources().getDisplayMetrics().density * size); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String stored=getSharedPreferences("agent",MODE_PRIVATE)
                .getString("selected_building","townhall");
        if(BuildingCatalog.get(stored)!=null) selectedBuildingId=BuildingCatalog.canonical(stored);
        buildUI();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
    }

    private void buildUI() {
        ScrollView scroll=new ScrollView(this);
        contentScroll=scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(245,234,208));
        LinearLayout main=new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(16),dp(8),dp(16),dp(10));
        scroll.addView(main);
        LinearLayout shell=new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout nav=new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(Color.rgb(53,38,31));
        String[] labels={"⌂ Обзор","♜ Здания","⌖ Карта","⚙ Настройки"};
        for(int i=0;i<4;i++){
            final int index=i;
            Button tab=new Button(this);
            tab.setAllCaps(false);
            tab.setText(labels[i]);
            tab.setTextSize(11);
            tab.setMinHeight(0);tab.setMinimumHeight(0);
            tab.setPadding(0,0,0,0);
            tab.setOnClickListener(v->showNavPage(index));
            nav.addView(tab,new LinearLayout.LayoutParams(0,dp(50),1));
            navTabs[i]=tab;
        }
        shell.addView(nav);
        setContentView(shell);
        for(int i=0;i<4;i++){
            LinearLayout page=new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setVisibility(View.GONE);
            main.addView(page);
            navPages[i]=page;
        }
        LinearLayout overview=navPages[0],buildings=navPages[1],
                map=navPages[2],settings=navPages[3];
        toolsContainer=new LinearLayout(this);
        toolsContainer.setOrientation(LinearLayout.VERTICAL);
        toolsContainer.setPadding(dp(12),dp(8),dp(12),dp(12));

        TextView title=text("♜  RoK Agent " + AgentVersion.get(this),20,Color.rgb(77,48,28));
        title.setTypeface(null,1);
        main.addView(title,0);
        main.addView(text("Городская мастерская • локально",12,
                Color.rgb(121,88,52)),1);
        main.addView(space(6),2);

        statusView=text("Проверяю сервис…",13,Color.rgb(25,51,80));
        statusView.setPadding(dp(12),dp(10),dp(12),dp(10));
        statusView.setBackgroundColor(Color.rgb(229,235,242));
        overview.addView(statusView);
        overview.addView(button("Включить плавающую кнопку в игре",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null) {toast("Включи специальные возможности");return;}
            svc.setFloatingPanelEnabled(true);
            openGame();
        }));
        overview.addView(button("＋ Добавить здание",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи сервис");return;}
            svc.openMarkerEditorAfterLaunch();
            openGame();
        }));
        overview.addView(button("⌖ Найти выбранное здание",this::confirmCameraSearch));
        overview.addView(button("♜ Открыть выбранное: ратуша / таверна", this::confirmOpenSelectedBuilding));
        overview.addView(button("Автопоиск зданий по меню (до 20 проверок)",
                this::confirmExploreCity));
        overview.addView(button("OCR: проверить открытое меню без касаний", () -> {
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи сервис");return;}
            svc.inspectOpenMenuAfterLaunch();
            openGame();
        }));
        overview.addView(space(8));

        buildings.addView(heading("Мои здания"));
        buildings.addView(text("Выбери здание. Ниже показан только его сохранённый образец.",
                12,Color.rgb(80,96,113)));
        buildings.addView(button("Выбрать здание",this::showBuildingCatalog));
        catalogSelectionView=text("🏰 Ратуша",15,Color.rgb(27,52,78));
        catalogSelectionView.setTypeface(null,1);
        buildings.addView(catalogSelectionView);

        LinearLayout previewRow=new LinearLayout(this);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        previewRow.setPadding(dp(8),dp(8),dp(8),dp(8));
        previewRow.setBackgroundColor(Color.rgb(234,238,243));
        referenceImage=new android.widget.ImageView(this);
        referenceImage.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        previewRow.addView(referenceImage,new LinearLayout.LayoutParams(dp(104),dp(84)));
        referenceCaption=text("Выбери здание",12,Color.rgb(46,70,91));
        referenceCaption.setPadding(dp(12),0,0,0);
        previewRow.addView(referenceCaption,
                new LinearLayout.LayoutParams(0,-2,1));
        buildings.addView(previewRow);
        buildings.addView(space(9));

        buildings.addView(text("Чтобы обучить другой ракурс или масштаб, повторно добавь уже размеченное здание. Приложение сохранит до четырёх опорных изображений.",
                12,Color.rgb(80,96,113)));
        buildings.addView(button("＋ Добавить здание прямо в игре",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи специальные возможности");return;}
            svc.openMarkerEditorAfterLaunch();
            openGame();
        }));
        buildings.addView(button("◉ Показать найденные здания",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи специальные возможности");return;}
            svc.showMarkersAfterLaunch();
            openGame();
        }));
        markerStatusView=text("Сохранённых меток пока нет",12,Color.rgb(75,90,107));
        markerStatusView.setPadding(0,dp(8),0,dp(8));
        buildings.addView(markerStatusView);
        buildings.addView(text("Поиск на экране не перемещает камеру к зданию. "
                +"После сдвига камеры метки появятся только при новом уверенном совпадении.",
                12,Color.rgb(111,97,76)));
        buildings.addView(space(7));

        map.addView(heading("Карта и поиск"));
        mapStatusView=text("Метки: ожидание",13,Color.rgb(66,49,31));
        map.addView(mapStatusView);
        map.addView(button("◉ Показать здания на экране",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи сервис");return;}
            svc.showMarkersAfterLaunch();
            openGame();
        }));
        map.addView(button("⌖ Найти выбранное здание — двигать камеру",
                this::confirmCameraSearch));
        map.addView(button("Проверяемо открыть выбранное",this::confirmOpenSelectedBuilding));
        map.addView(button("Исследовать город и запомнить здания",this::confirmExploreCity));
        explorerReportView=text("Журнал поиска появится после запуска",11,
                Color.rgb(62,81,98));
        explorerReportView.setTextIsSelectable(true);
        map.addView(heading("Журнал исследования"));
        map.addView(explorerReportView);
        map.addView(button("Копировать журнал поиска",()->{
            String journal=getSharedPreferences("agent",MODE_PRIVATE)
                    .getString("explorer_events","");
            android.content.ClipboardManager clipboard=
                    (android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                        "RoK Explorer",journal));
                toast("Журнал скопирован");
            }
        }));
        map.addView(text("Камера сдвигается только по твоей команде. "
                +"Поиск не гарантирует результат или возврат к исходному виду.",
                12,Color.rgb(105,75,47)));
        map.addView(button("■ СТОП",this::stopActionsNow));

        settings.addView(button("Сохранённые здания и удаление",this::showTemplateManager));
        settings.addView(button("⚙ Сервисные инструменты",this::showToolsDialog));
        settings.addView(button("СТОП — отменить действия",this::stopActionsNow));
        settings.addView(space(8));

        screenView=text("Экран ещё не проверен",12,Color.rgb(45,67,90));
        settings.addView(screenView);
        recommendationView=text("Совет появится после анализа",12,Color.rgb(91,102,112));
        settings.addView(recommendationView);
        diagnosticView=text("Техническая диагностика",12,Color.rgb(64,84,100));

        toolsContainer.addView(heading("Настройки сервиса"));
        toolsContainer.addView(button("Включить специальные возможности",()->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        toolsContainer.addView(button("Отключить плавающую кнопку",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc!=null)svc.setFloatingPanelEnabled(false);
            else getSharedPreferences("agent",MODE_PRIVATE).edit()
                    .putBoolean("overlay_enabled",false).apply();
            toast("Плавающая кнопка отключена");
        }));
        toolsContainer.addView(button("Определить экран (без касаний)",()->{
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null){toast("Включи сервис");return;}
            svc.detectGameScreenAfterLaunch();
            openGame();
        }));
        toolsContainer.addView(diagnosticView);
        toolsContainer.addView(space(10));

        LinearLayout legacy=new LinearLayout(this);
        legacy.setOrientation(LinearLayout.VERTICAL);
        toolsContainer.addView(button("Обучение по снимку (дополнительно) ▾", () -> {
            boolean expanded=legacy.getVisibility()==View.VISIBLE;
            legacy.setVisibility(expanded?View.GONE:View.VISIBLE);
        }));
        toolsContainer.addView(legacy);
        legacy.setVisibility(View.GONE);
        legacy.addView(text("Здесь оставлены прежние инструменты для ручной диагностики.",
                12,Color.rgb(70,88,110)));
        legacy.addView(button("Выбрать здание из каталога", this::showBuildingCatalog));
        legacy.addView(text("Здесь показывается ПОСЛЕДНИЙ ОБЩИЙ СНИМОК игры, а не фотография выбранного здания. Для обучения сделай новый снимок.", 12, Color.DKGRAY));
        legacy.addView(button("Сделать снимок игры через 5 секунд", () -> {
            AgentAccessibilityService svc=AgentAccessibilityService.instance();
            if(svc==null) {toast("Включи сервис специальных возможностей");return;}
            svc.captureAfterLaunch();
            openGame();
        }));
        cropView=new RegionSelectorView(this);
        LinearLayout.LayoutParams cropParams=new LinearLayout.LayoutParams(-1,dp(250));
        cropParams.topMargin=dp(8);
        cropParams.bottomMargin=dp(8);
        legacy.addView(cropView,cropParams);
        legacy.addView(button("📍 Поставить метку на снимке", () -> {
            if(lastImage==null) {toast("Сначала сделай снимок города");return;}
            BuildingCatalog.Entry chosen=BuildingCatalog.get(selectedBuildingId);
            cropView.setMarkerMode(true,(x,y)->saveBuildingMarker(x,y));
            toast("Нажми на здание: "+chosen.label);
        }));
        legacy.addView(button("Проверить метки на снимке", this::verifyBuildingMarkers));
        legacy.addView(space(12));

        LinearLayout advanced=new LinearLayout(this);
        advanced.setOrientation(LinearLayout.VERTICAL);
        toolsContainer.addView(button("Дополнительные инструменты ▾", () -> {
            boolean visible=advanced.getVisibility()==View.VISIBLE;
            advanced.setVisibility(visible?View.GONE:View.VISIBLE);
        }));
        toolsContainer.addView(advanced);
        advanced.setVisibility(View.GONE);
        advanced.addView(text("Имя кнопки (латиница, например map или search):", 13, Color.DKGRAY));
        nameField = new EditText(this);
        nameField.setSingleLine(true);
        nameField.setText("map");
        nameField.setSelectAllOnFocus(true);
        advanced.addView(nameField);
        advanced.addView(button("3. Сохранить выделенную кнопку", this::saveTemplate));
        advanced.addView(button("Сохранить название выбранного здания", () ->
                saveTemplateNamed("id_" + selectedBuildingId, true)));
        advanced.addView(button("Сохранить уникальную деталь здания", () ->
                saveTemplateNamed("building_" + selectedBuildingId, false)));
        advanced.addView(text("Для названия выделяй только слово «Ратуша», «Таверна» и т. п. "
                + "Высота области должна быть достаточной для распознавания (обычно 25–40 пикселей). "
                + "Для уникальной детали выбирай отличительную часть здания, "
                + "но не общую рамку окна. Ранее обученные шаблоны сохраняются.",
                12, Color.DKGRAY));
        templateList = text("Сохранённых образцов пока нет", 12, Color.DKGRAY);
        advanced.addView(templateList);
        advanced.addView(space(16));

        advanced.addView(heading("Проверка и сценарий"));
        advanced.addView(button("4. Найти и нажать эту кнопку один раз", () -> {
            String name = nameField.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            new AlertDialog.Builder(this).setTitle("Подтвердить касание")
                    .setMessage("Через 5 секунд программа найдёт образец «" + name
                            + "» и один раз нажмёт на него ТОЛЬКО внутри Rise of Kingdoms. Продолжить?")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Запустить", (d, w) -> run(Arrays.asList(name)))
                    .show();
        }));
        advanced.addView(text("Сценарий: имена сохранённых кнопок через запятую (не более 6):", 13, Color.DKGRAY));
        stepsField = new EditText(this);
        stepsField.setSingleLine(true);
        stepsField.setHint("map, search, confirm");
        advanced.addView(stepsField);
        advanced.addView(button("Запустить сценарий (максимум 6 касаний)", () -> {
            String raw = stepsField.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            List<String> sequence = new ArrayList<>();
            for (String piece : raw.split(",")) {
                if (!piece.trim().isEmpty()) sequence.add(piece.trim());
            }
            if (sequence.isEmpty() || sequence.size() > 6) { toast("Укажи от 1 до 6 кнопок"); return; }
            new AlertDialog.Builder(this).setTitle("Запуск последовательности")
                    .setMessage("Приложение выполнит не более " + sequence.size()
                            + " касаний в Rise of Kingdoms. Не добавляй покупки, ускорения или рискованные команды. "
                            + "Остановить можно через уведомление.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Запустить", (d, w) -> run(sequence))
                    .show();
        }));
        advanced.addView(space(12));

        toolsContainer.addView(text("Это экспериментальный помощник. "
                +"Использование игровых ботов может противоречить правилам игры. "
                +"Сценарии выполняются только после явного запуска.",
                12,Color.rgb(117,66,40)));
        showNavPage(0);
    }

    private void showNavPage(int index) {
        if(index<0||index>=navPages.length)return;
        for(int i=0;i<navPages.length;i++){
            navPages[i].setVisibility(i==index?View.VISIBLE:View.GONE);
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(i==index?Color.rgb(151,99,46):Color.rgb(53,38,31));
            bg.setStroke(dp(1),Color.rgb(192,145,65));
            navTabs[i].setBackground(bg);
            navTabs[i].setTextColor(i==index?Color.WHITE:Color.rgb(240,212,168));
        }
        if(contentScroll!=null)contentScroll.post(()->contentScroll.scrollTo(0,0));
    }
    private void confirmExploreCity() {
        new AlertDialog.Builder(this)
                .setTitle("Автоматическое исследование города")
                .setMessage("Агент проверит до 20 точек в центре города, " +
                        "попытается открыть сведения о зданиях, прочитает название " +
                        "и запомнит только дважды подтверждённую ратушу или таверну. " +
                        "Камера не перемещается, строительство и покупки не выполняются. " +
                        "Кнопка СТОП отменяет поиск.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Исследовать",(d,w)->{
                    AgentAccessibilityService svc=AgentAccessibilityService.instance();
                    if(svc==null){toast("Включи специальные возможности");return;}
                    svc.startCityExplorerAfterLaunch();
                    openGame();
                }).show();
    }

    private void confirmOpenSelectedBuilding() {
        BuildingCatalog.Entry building=BuildingCatalog.get(selectedBuildingId);
        if(building==null)return;
        new AlertDialog.Builder(this).setTitle("Проверяемое открытие: "+building.label)
                .setMessage("Разрешить одно касание выбранного здания? " +
                        "Внешний вид будет проверен двумя кадрами, а идентичность — " +
                        "по тексту открытого меню (OCR русский/английский). " +
                        "При неуверенности агент остановится. Кнопка СТОП отменяет действие.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Открыть",(d,w)->{
                    AgentAccessibilityService svc=AgentAccessibilityService.instance();
                    if(svc==null){toast("Включи сервис");return;}
                    svc.openBuildingAfterLaunch(building.id);
                    openGame();
                }).show();
    }
    private void confirmCameraSearch() {
        BuildingCatalog.Entry entry=BuildingCatalog.get(selectedBuildingId);
        if(entry==null)return;
        new AlertDialog.Builder(this).setTitle("Поиск: "+entry.label)
                .setMessage("Разрешить до четырёх коротких сдвигов камеры? "
                        +"Поиск не гарантирует обнаружения и точного возврата. "
                        +"Кнопка СТОП прервёт процесс.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Начать",(d,w)->{
                    AgentAccessibilityService svc=AgentAccessibilityService.instance();
                    if(svc==null){toast("Включи сервис");return;}
                    svc.findBuildingWithCameraAfterLaunch(entry.id);
                    openGame();
                }).show();
    }
    private void showToolsDialog() {
        if(toolsContainer==null)return;
        android.view.ViewParent parent=toolsContainer.getParent();
        if(parent instanceof android.view.ViewGroup)
            ((android.view.ViewGroup)parent).removeView(toolsContainer);
        ScrollView contents=new ScrollView(this);
        contents.addView(toolsContainer);
        new AlertDialog.Builder(this).setTitle("Настройки и обучение")
                .setView(contents).setPositiveButton("Закрыть",null).show();
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }
    private TextView heading(String s) {
        TextView t = text(s, 19, Color.rgb(28, 52, 80));
        t.setTypeface(null, 1);
        return t;
    }
    private View space(int height) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(height)));
        return v;
    }
    private Button button(String title, Runnable action) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setMinHeight(dp(38));
        b.setPadding(dp(12),dp(9),dp(12),dp(9));
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(Color.rgb(76,53,35));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1),Color.rgb(194,148,70));
        b.setBackgroundTintList(null);
        b.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(0,dp(3),0,dp(3));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private void openGame() {
        Intent start = getPackageManager().getLaunchIntentForPackage(AgentAccessibilityService.GAME_PACKAGE);
        if (start != null) {
            start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(start);
        } else {
            toast("Не удалось открыть игру. Открой Rise of Kingdoms вручную сейчас");
        }
    }

    private void selectBuilding(String id) {
        if (BuildingCatalog.get(id) == null) return;
        selectedBuildingId=id;
        getSharedPreferences("agent",MODE_PRIVATE).edit()
                .putString("selected_building",id).apply();
        // Old global screenshots must never be mistaken for this building.
        if(cropView!=null)cropView.setScreenshot(null);
        if(lastImage!=null){lastImage.recycle();lastImage=null;}
        File latest=new File(new File(getFilesDir(),"captures"),"latest.png");
        loadedScreenshotMtime=latest.lastModified();
        markerVerificationMessage=null;
        updateCatalogControls();
    }


    private void saveBuildingMarker(int x,int y) {
        if(lastImage==null) {toast("Сначала сделай снимок города");return;}
        BuildingCatalog.Entry entry=BuildingCatalog.get(selectedBuildingId);
        MarkerGeometry.Box box=MarkerGeometry.anchorCrop(
                lastImage.getWidth(),lastImage.getHeight(),x,y);
        if(entry==null || box==null) {toast("Не удалось выделить метку");return;}
        File anchor=BuildingMarkerStore.imageFile(this,entry.id);
        File dir=anchor.getParentFile();
        if(!dir.exists()&&!dir.mkdirs()) {toast("Не удалось создать папку");return;}
        Bitmap sample=null;
        try {
            sample=Bitmap.createBitmap(lastImage,box.left,box.top,box.width,box.height);
            try(FileOutputStream out=new FileOutputStream(anchor)) {
                if(!sample.compress(Bitmap.CompressFormat.PNG,100,out))
                    throw new java.io.IOException("Невозможно записать PNG");
            }
            // Preserve the previous reference for a different camera/lighting view.
            SceneVariantStore.archiveBeforeReplace(this,entry.id);
            // A complete scene is needed to distinguish same-looking buildings by
            // their neighbors; the existing small crop remains backward-compatible.
            try(FileOutputStream out=new FileOutputStream(
                    BuildingMarkerStore.sceneFile(this,entry.id))) {
                if(!lastImage.compress(Bitmap.CompressFormat.PNG,100,out))
                    throw new java.io.IOException("Не удалось сохранить окружение здания");
            }
            BuildingMarkerStore.save(this,entry.id,x,y,
                    lastImage.getWidth(),lastImage.getHeight(),loadedScreenshotMtime);
            markerVerificationMessage=null;
            refreshMarkerIcons();
            updateMarkerStatus();
            updateCatalogControls();
            toast(entry.icon+" Метка «"+entry.label+"» сохранена");
        } catch(Exception e) {
            toast("Ошибка сохранения метки: "+e.getMessage());
        } finally {
            if(sample!=null)sample.recycle();
        }
    }

    private void refreshMarkerIcons() {
        if(cropView==null) return;
        cropView.clearMarkerIcons();
        if(lastImage==null) return;
        for(BuildingMarkerStore.Marker marker:BuildingMarkerStore.all(this)) {
            if(marker.screenshotMtime!=loadedScreenshotMtime
                    || marker.screenWidth!=lastImage.getWidth()
                    || marker.screenHeight!=lastImage.getHeight()) continue;
            BuildingCatalog.Entry entry=BuildingCatalog.get(marker.id);
            if(entry!=null)cropView.addMarkerIcon(entry.icon,marker.x,marker.y,false);
        }
    }

    private void updateMarkerStatus() {
        if(markerStatusView==null) return;
        int count=BuildingMarkerStore.all(this).size();
        if(markerVerificationMessage!=null
                && markerVerificationScreenshotMtime==loadedScreenshotMtime) {
            markerStatusView.setText(markerVerificationMessage);
            return;
        }
        markerStatusView.setText("Метки: "+count+" из "+BuildingCatalog.entries().length
                +". Для нового снимка нажми «Проверить метки». "
                +"После перемещения города координаты не считаются подтверждёнными.");
    }

    private static final class MarkerCandidate {
        final BuildingMarkerStore.Marker marker;
        final float score;
        final int x,y;
        MarkerCandidate(BuildingMarkerStore.Marker marker,float score,int x,int y) {
            this.marker=marker;this.score=score;this.x=x;this.y=y;
        }
    }

    private void verifyBuildingMarkers() {
        File latest=new File(new File(getFilesDir(),"captures"),"latest.png");
        final long sourceMtime=latest.lastModified();
        if(!latest.isFile()||sourceMtime==0L) {
            toast("Сначала сделай снимок города");return;
        }
        List<BuildingMarkerStore.Marker> saved=BuildingMarkerStore.all(this);
        if(saved.isEmpty()) {toast("Сначала поставь метку хотя бы одного здания");return;}
        markerVerificationMessage=null;
        markerStatusView.setText("Проверяю геометрию зданий на снимке…");
        new Thread(() -> {
            Bitmap frame=BitmapFactory.decodeFile(latest.getAbsolutePath());
            List<MarkerCandidate> candidates=new ArrayList<>();
            if(frame!=null) {
                BuildingVisionEngine engine=new BuildingVisionEngine();
                BuildingVisionEngine.Frame analysis=null;
                try {
                    analysis=engine.prepare(frame);
                    if(analysis!=null)for(BuildingMarkerStore.Marker m:saved) {
                        BuildingVisionEngine.Observation found=engine.locate(
                            analysis,m,BuildingMarkerStore.sceneFile(this,m.id),
                            BuildingMarkerStore.imageFile(this,m.id));
                        if(found==null)continue;
                        candidates.add(new MarkerCandidate(m,found.confidence,
                            MarkerGeometry.denormalized(found.x,frame.getWidth()),
                            MarkerGeometry.denormalized(found.y,frame.getHeight())));
                    }
                } catch(Exception error) {
                    android.util.Log.w("RoKVision","Offline marker check failed",error);
                } finally {
                    if(analysis!=null)analysis.close();
                    engine.reset();
                    frame.recycle();
                }
            }
            runOnUiThread(() -> {
                if(isFinishing()||cropView==null)return;
                if(loadedScreenshotMtime!=sourceMtime) {
                    markerStatusView.setText("Снимок изменился, повтори проверку");
                    return;
                }
                cropView.clearMarkerIcons();
                int verified=0,ambiguous=0;
                for(MarkerCandidate candidate:candidates) {
                    float rival=-1f;
                    for(MarkerCandidate other:candidates) {
                        if(candidate==other)continue;
                        if(Math.abs(candidate.x-other.x)<=75
                                && Math.abs(candidate.y-other.y)<=75)
                            rival=Math.max(rival,other.score);
                    }
                    if(candidate.score<.953f || (rival>=0f && candidate.score-rival<.028f)) {
                        ambiguous++;
                        continue;
                    }
                    if(lastImage==null)continue;
                    if(candidate.x<0||candidate.y<0||candidate.x>=lastImage.getWidth()
                            ||candidate.y>=lastImage.getHeight())continue;
                    BuildingCatalog.Entry entry=BuildingCatalog.get(candidate.marker.id);
                    if(entry==null)continue;
                    cropView.addMarkerIcon(entry.icon,
                            MarkerGeometry.normalized(candidate.x,lastImage.getWidth()),
                            MarkerGeometry.normalized(candidate.y,lastImage.getHeight()),true);
                    verified++;
                }
                markerVerificationScreenshotMtime=sourceMtime;
                markerVerificationMessage="Геометрически подтверждено: "+verified
                        +" из "+saved.size()
                        +(ambiguous>0?" • неуверенных совпадений: "+ambiguous:"")
                        +". Метки не запускают касания.";
                updateMarkerStatus();
            });
        },"RoK-marker-verifier").start();
    }

    private void showTemplateManager() {
        File folder=new File(getFilesDir(),"templates");
        File[] files=folder.listFiles((dir,name)->name.endsWith(".png"));
        if(files==null||files.length==0) {
            new AlertDialog.Builder(this).setTitle("Сохранённые изображения")
                    .setMessage("Сохранённых изображений нет")
                    .setPositiveButton("ОК",null).show();
            return;
        }
        java.util.Arrays.sort(files,java.util.Comparator.comparing(File::getName));
        String[] titles=new String[files.length];
        for(int i=0;i<files.length;i++) {
            String file=files[i].getName();
            String name=file.substring(0,file.length()-4);
            if(name.startsWith("marker_")) {
                BuildingCatalog.Entry entry=BuildingCatalog.get(
                        name.substring("marker_".length()));
                titles[i]=(entry==null?"📍":entry.icon)+"  "+file;
            } else {
                BuildingCatalog.Entry entry=BuildingCatalog.get(name);
                titles[i]=(entry==null?"🖼":entry.icon)+"  "+file;
            }
        }
        new AlertDialog.Builder(this).setTitle("Сохранённые изображения: "+files.length)
                .setItems(titles,(dialog,which)->showTemplateDetails(files[which]))
                .setNeutralButton("Очистить все", (dialog,which)->confirmClearTemplates())
                .setNegativeButton("Закрыть",null).show();
    }

    private void showTemplateDetails(File file) {
        if(!file.isFile()) {toast("Изображение уже удалено");return;}
        android.widget.ImageView image=new android.widget.ImageView(this);
        image.setAdjustViewBounds(true);
        image.setMaxHeight(dp(230));
        image.setPadding(dp(10),dp(10),dp(10),dp(10));
        image.setImageURI(android.net.Uri.fromFile(file));
        new AlertDialog.Builder(this)
                .setTitle(file.getName())
                .setView(image)
                .setNegativeButton("Назад",(d,w)->showTemplateManager())
                .setNeutralButton("Заменить",(d,w)->{
                    String name=file.getName().replace(".png","");
                    if(name.startsWith("marker_")) {
                        String id=name.substring("marker_".length());
                        if(BuildingCatalog.get(id)!=null)selectBuilding(id);
                        toast("Открой снимок и поставь новую метку поверх старой");
                    } else {
                        nameField.setText(name);
                        toast("Сделай снимок, выдели область и сохрани повторно");
                    }
                })
                .setPositiveButton("Удалить",(d,w)->confirmDeleteTemplate(file))
                .show();
    }

    private void confirmDeleteTemplate(File file) {
        new AlertDialog.Builder(this).setTitle("Удалить изображение?")
                .setMessage(file.getName()+" будет удалено из приложения. Действие необратимо.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Удалить",(d,w)->{
                    boolean deleted=deleteTemplateFile(file);
                    markerVerificationMessage=null;
                    toast(deleted?"Удалено":"Не удалось удалить");
                    refreshMarkerIcons();
                    updateMarkerStatus();
                    updateCatalogControls();
                    updateTemplateList();
                    showTemplateManager();
                }).show();
    }

    private boolean deleteTemplateFile(File file) {
        String name=file.getName();
        if(name.startsWith("marker_")&&name.endsWith(".png")) {
            String id=name.substring("marker_".length(),name.length()-4);
            if(BuildingCatalog.get(id)!=null)
                return BuildingMarkerStore.delete(this,id);
        }
        return !file.exists() || file.delete();
    }

    private void confirmClearTemplates() {
        new AlertDialog.Builder(this)
                .setTitle("Удалить все изображения?")
                .setMessage("Все обученные кнопки, здания и метки будут удалены. "
                        +"Настройки приложения останутся. Отменить удаление нельзя.")
                .setNegativeButton("Отмена",null)
                .setPositiveButton("Удалить всё",(d,w)->{
                    File folder=new File(getFilesDir(),"templates");
                    File[] files=folder.listFiles((dir,name)->name.endsWith(".png"));
                    boolean ok=true;
                    if(files!=null)for(File file:files) ok=deleteTemplateFile(file)&&ok;
                    markerVerificationMessage=null;
                    toast(ok?"Все изображения удалены":"Некоторые изображения не удалены");
                    refreshMarkerIcons();
                    updateMarkerStatus();
                    updateCatalogControls();
                    updateTemplateList();
                }).show();
    }

    private void stopActionsNow() {
        AgentAccessibilityService svc=AgentAccessibilityService.instance();
        if(svc!=null)svc.stopNow("Остановлено пользователем");
        else getSharedPreferences("agent",MODE_PRIVATE).edit()
                .putBoolean("allowed",false).apply();
        refresh();
    }

    private void showBuildingCatalog() {
        BuildingCatalog.Entry[] entries=BuildingCatalog.entries();
        String[] items=new String[entries.length];
        for(int i=0;i<entries.length;i++) {
            BuildingCatalog.Entry entry=entries[i];
            boolean marked=BuildingMarkerStore.get(this,entry.id)!=null;
            items[i]=entry.icon+"  "+entry.label+(marked?"   ✓ метка":"");
        }
        new AlertDialog.Builder(this).setTitle("Выбрать здание")
                .setItems(items,(dialog,which)->selectBuilding(entries[which].id))
                .setNegativeButton("Отмена",null).show();
    }

    private void updateCatalogControls() {
        BuildingCatalog.Entry item=BuildingCatalog.get(selectedBuildingId);
        if(item==null)return;
        boolean marked=BuildingMarkerStore.get(this,item.id)!=null;
        if(catalogSelectionView!=null)
            catalogSelectionView.setText(item.icon+" "+item.label
                    +(marked?"  ·  Сохранено":"  ·  Не обучено"));
        File file=BuildingMarkerStore.imageFile(this,item.id);
        long modified=file.isFile()?file.lastModified():-1;
        if(referenceImage==null || referenceCaption==null)return;
        if(item.id.equals(lastPreviewId) && modified==lastPreviewModified)return;
        referenceImage.setImageDrawable(null);
        if(lastPreviewBitmap!=null){lastPreviewBitmap.recycle();lastPreviewBitmap=null;}
        lastPreviewId=item.id;
        lastPreviewModified=modified;
        if(marked && file.isFile()) {
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inSampleSize=2;
            Bitmap preview=BitmapFactory.decodeFile(file.getAbsolutePath(),options);
            if(preview!=null) {
                lastPreviewBitmap=preview;
                referenceImage.setImageBitmap(preview);
                referenceCaption.setText("Сохранённая метка:\n"+item.label
                        +"\n"+ConfirmedBuildingStore.summary(this,item.id));
                return;
            }
        }
        referenceCaption.setText("Для «"+item.label+"» изображения нет.\n"
                +"Нажми «Добавить здание прямо в игре»");
    }

    private void saveTemplate() {
        String name = nameField.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
        saveTemplateNamed(name,false);
    }

    private void saveTemplateNamed(String name,boolean title) {
        if (!name.matches("[a-z0-9_-]{1,25}")) {
            toast("Имя: 1–25 латинских букв, цифр, _ или -"); return;
        }
        int requiredTitleHeight=lastImage==null ? 32
                : Math.max(22,(int)Math.ceil(9.0*lastImage.getWidth()/600.0));
        Bitmap selected = title
                ? cropView.getSelectedCrop(48,requiredTitleHeight)
                : cropView.getSelectedCrop();
        if (selected == null) {
            toast(title ? "Выдели надпись шириной от 48 пикселей, с достаточной высотой"
                    : "Выдели область не меньше 40×40 пикселей"); return;
        }
        File dir = new File(getFilesDir(), "templates");
        if (!dir.exists() && !dir.mkdirs()) { toast("Не удалось создать папку"); return; }
        File target = new File(dir, name + ".png");
        try (FileOutputStream out = new FileOutputStream(target)) {
            selected.compress(Bitmap.CompressFormat.PNG, 100, out);
            toast("Образец «" + name + "» сохранён!");
            updateTemplateList();
            updateCatalogControls();
        } catch (Exception e) { toast("Ошибка: " + e.getMessage()); }
        finally { selected.recycle(); }
    }

    private void run(List<String> targets) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
            toast("Сначала разреши уведомления: в них будет кнопка СТОП");
            return;
        }
        AgentAccessibilityService svc = AgentAccessibilityService.instance();
        if (svc == null) { toast("Сначала включи сервис специальных возможностей"); return; }
        svc.runSequence(targets);
        openGame();
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }
    @Override protected void onPause() {
        handler.removeCallbacks(refreshTask);
        super.onPause();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacks(refreshTask);
        if (lastImage != null) { cropView.setScreenshot(null); lastImage.recycle(); lastImage = null; }
        if(referenceImage!=null)referenceImage.setImageDrawable(null);
        if(lastPreviewBitmap!=null){lastPreviewBitmap.recycle();lastPreviewBitmap=null;}
        super.onDestroy();
    }

    private void refresh() {
        String savedSelection=getSharedPreferences("agent",MODE_PRIVATE)
                .getString("selected_building","townhall");
        String resolvedSelection=BuildingCatalog.canonical(savedSelection);
        if(resolvedSelection!=null && !resolvedSelection.equals(selectedBuildingId)) {
            selectedBuildingId=resolvedSelection;
            lastPreviewId=null;  // The in-game overlay can change the selected building.
        }
        boolean connected = AgentAccessibilityService.instance() != null;
        String status = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("status", "Готово к настройке");
        statusView.setText((connected ? "Сервис: ВКЛЮЧЁН" : "Сервис: ВЫКЛЮЧЕН") + "\n" + status);
        String rawScreen=getSharedPreferences("agent", MODE_PRIVATE)
                .getString("screen_state", "Экран: ещё не проверен");
        int detailsStart=rawScreen.indexOf(" (map ");
        screenView.setText(detailsStart>=0 ? rawScreen.substring(0,detailsStart) : rawScreen);
        String adviceTitle = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("recommendation_title", "Сначала определи экран");
        String adviceReason = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("recommendation_reason", "Рекомендация появится после нового снимка.");
        recommendationView.setText("Совет: " + adviceTitle + "\n" + adviceReason);
        android.content.SharedPreferences prefs = getSharedPreferences("agent", MODE_PRIVATE);
        long analyzed = prefs.getLong("analysis_timestamp", 0L);
        long age = analyzed <= 0L ? -1L : Math.max(0L,
                (System.currentTimeMillis() - analyzed) / 1000L);
        String freshness = age < 0 ? "Свежая проверка отсутствует"
                : age > 60 ? "УСТАРЕЛО (" + age + " с назад)"
                : "Проверено " + age + " с назад";
        if(explorerReportView!=null) {
            String journal=prefs.getString("explorer_events","");
            explorerReportView.setText(journal.isEmpty()?
                    "Исследование ещё не запускалось":journal);
        }
        String history = prefs.getString("diagnostic_events", "");
        int end = history.indexOf('\n');
        if (end > 0) history = history.substring(0, end);
        diagnosticView.setText("Полный экран: " + rawScreen + "\nПроверка: " + freshness
                + "\nПочему: " + prefs.getString("vision_reason", "ещё нет диагностики")
                + "\nСледующая задача: " + prefs.getString("planned_task", "Уточнить экран")
                + "\nСтатус: " + prefs.getString("planned_task_status", "ЗАБЛОКИРОВАНО")
                + "\nЖурнал (последняя запись): " + history);
        File latest = new File(new File(getFilesDir(), "captures"), "latest.png");
        if (latest.exists() && latest.lastModified() != loadedScreenshotMtime) {
            Bitmap loaded = BitmapFactory.decodeFile(latest.getAbsolutePath());
            if (loaded != null) {
                cropView.setScreenshot(loaded);
                cropView.requestLayout();
                if (lastImage != null) lastImage.recycle();
                lastImage = loaded;
                loadedScreenshotMtime = latest.lastModified();
                markerVerificationMessage=null;
                refreshMarkerIcons();
            }
        }
        updateTemplateList();
        updateCatalogControls();
        updateMarkerStatus();
        if(mapStatusView!=null && markerStatusView!=null)
            mapStatusView.setText(markerStatusView.getText());
    }

    private void updateTemplateList() {
        File dir = new File(getFilesDir(), "templates");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".png"));
        if (files == null || files.length == 0) templateList.setText("Сохранённых образцов пока нет");
        else {
            java.util.Arrays.sort(files, java.util.Comparator.comparing(File::getName));
            StringBuilder names = new StringBuilder("Готовые кнопки: ");
            for (File f : files) names.append(f.getName().replace(".png", "")).append("  ");
            templateList.setText(names.toString());
        }
    }
}
