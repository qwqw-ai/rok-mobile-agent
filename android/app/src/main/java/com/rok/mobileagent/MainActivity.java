package com.rok.mobileagent;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
    private final List<Button> catalogButtons = new ArrayList<>();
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
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(244, 247, 252));
        LinearLayout main = new LinearLayout(this);
        main.setPadding(dp(18), dp(24), dp(18), dp(32));
        main.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(main);
        setContentView(scroll);

        TextView title = text("RoK Mobile Agent 0.2.3", 24, Color.rgb(22, 39, 61));
        title.setTypeface(null, 1);
        main.addView(title);
        main.addView(text("Независимый игровой помощник • локально • без root и ChatGPT", 13, Color.DKGRAY));
        main.addView(space(12));

        statusView = text("Проверка состояния…", 14, Color.rgb(25, 46, 69));
        statusView.setPadding(dp(12), dp(12), dp(12), dp(12));
        statusView.setBackgroundColor(Color.rgb(226, 234, 246));
        main.addView(statusView);
        main.addView(space(8));
        main.addView(heading("Плавающая панель поверх игры"));
        main.addView(button("Включить плавающую кнопку RoK", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc == null) { toast("Включи сервис специальных возможностей"); return; }
            svc.setFloatingPanelEnabled(true);
            toast("Плавающая кнопка появится поверх Rise of Kingdoms");
            openGame();
        }));
        main.addView(button("Отключить плавающую кнопку", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc != null) svc.setFloatingPanelEnabled(false);
            else getSharedPreferences("agent", MODE_PRIVATE).edit()
                    .putBoolean("overlay_enabled", false).apply();
            toast("Плавающая кнопка отключена");
        }));
        main.addView(text("Плавающая панель. Нажми «Анализ + совет», "
                + "чтобы получить свежий снимок и рекомендацию без игровых действий.",
                12, Color.DKGRAY));
        main.addView(text("Нажми RoK поверх игры, чтобы открыть меню: "
                + "снимок, определение экрана, СТОП и возвращение в приложение. "
                + "Кнопку можно перетаскивать. Работает только с включённым сервисом "
                + "и скрывается вне игры.", 12, Color.DKGRAY));
        main.addView(space(12));
        screenView = text("Экран: ещё не проверен", 14, Color.rgb(28, 52, 80));
        screenView.setPadding(dp(12), dp(10), dp(12), dp(10));
        screenView.setBackgroundColor(Color.rgb(231, 238, 244));
        main.addView(screenView);
        recommendationView = text("Совет: сначала проверь экран", 13, Color.rgb(38, 60, 85));
        recommendationView.setPadding(dp(12), dp(9), dp(12), dp(9));
        recommendationView.setBackgroundColor(Color.rgb(244, 237, 218));
        main.addView(recommendationView);
        diagnosticView = text("Диагностика: нет свежего анализа", 12, Color.rgb(58, 76, 100));
        diagnosticView.setPadding(dp(12), dp(9), dp(12), dp(9));
        diagnosticView.setBackgroundColor(Color.rgb(233, 239, 244));
        main.addView(diagnosticView);
        main.addView(text("Рекомендации основаны на распознанном экране, а не на чтении ресурсов. "
                + "Планировщик не запускает игровые действия.", 12, Color.DKGRAY));
        main.addView(text("Первый модуль решений даёт только подсказки по типу экрана. "
                + "Он не проверяет ресурсы и не делает касаний.", 12, Color.DKGRAY));
        main.addView(button("Определить экран (без касаний)", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc == null) { toast("Сначала включи сервис"); return; }
            svc.detectGameScreenAfterLaunch();
            openGame();
        }));
        main.addView(text("Проверка через 5 секунд: профиль, здание, диалог, город, карта "
                + "или неизвестно. Образцы profile / building / dialog сохраняются отдельно. "
                + "Касаний не будет.", 12, Color.DKGRAY));
        main.addView(space(12));
        main.addView(button("1. Включить специальные возможности", () ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        main.addView(text("Найди «RoK Mobile Agent: управление игрой» и включи сервис. "
                + "Доступ даётся вручную и может быть отключён в настройках Android.", 13, Color.DKGRAY));
        main.addView(space(14));

        main.addView(heading("Каталог зданий"));
        main.addView(text("Выбери здание из каталога, открой его игровое меню и сделай снимок. "
                + "Выдели только надпись с названием в верхней части окна: "
                + "нажимать на саму игру при обучении не нужно.",
                12, Color.DKGRAY));
        BuildingCatalog.Entry[] all=BuildingCatalog.entries();
        for (int i=0; i<all.length; i+=2) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int j=i; j<Math.min(i+2,all.length); j++) {
                    BuildingCatalog.Entry entry=all[j];
                    Button item=button(entry.label, () -> selectBuilding(entry.id));
                    item.setTag(entry.id);
                    item.setTextSize(12);
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(58),1);
                    lp.setMargins(dp(2),dp(2),dp(2),dp(2));
                    row.addView(item,lp);
                    catalogButtons.add(item);
                }
                main.addView(row);
        }
        catalogSelectionView=text("Выбрано: Ратуша",13,Color.rgb(28,52,80));
        main.addView(catalogSelectionView);
        main.addView(space(12));

        main.addView(heading("Снимок и обучение кнопок / меню"));
        main.addView(text("Для конкретных зданий сохраняй Tavern, townhall или building_*. "
                + "Когда два здания дают похожие оценки, выдели только надпись в шапке "
                + "окна и сохрани её как id_townhall или id_tavern. "
                + "Программа также анализирует первое слово на уже обученных образцах "
                + "полного окна. Это дополнительный образец, старые не удаляй. "
                + "После сохранения нажми «Анализ + совет».",
                12, Color.DKGRAY));
        main.addView(text("Для определения меню сохрани отдельные образцы с именами profile "
                + "(заголовок профиля правителя), building (уникальный заголовок здания) "
                + "или dialog (уникальный заголовок окна). Выделяй характерный фрагмент "
                + "самого меню, не фон игры. Распознавание не выполняет касаний.",
                12, Color.DKGRAY));
        main.addView(button("2. Открыть игру и сделать снимок через 5 секунд", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc == null) { toast("Сначала включи сервис специальных возможностей"); return; }
            svc.captureAfterLaunch();
            openGame();
        }));
        main.addView(text("Вернись в это приложение после снимка. На изображении проведи пальцем "
                + "по кнопке, чтобы выделить область. Для надёжности выбирай кнопку целиком.", 13, Color.DKGRAY));

        cropView = new RegionSelectorView(this);
        LinearLayout.LayoutParams cropParams = new LinearLayout.LayoutParams(-1, dp(250));
        cropParams.topMargin = dp(8);
        cropParams.bottomMargin = dp(8);
        main.addView(cropView, cropParams);
        main.addView(text("Имя кнопки (латиница, например map или search):", 13, Color.DKGRAY));
        nameField = new EditText(this);
        nameField.setSingleLine(true);
        nameField.setText("map");
        nameField.setSelectAllOnFocus(true);
        main.addView(nameField);
        main.addView(button("3. Сохранить выделенную кнопку", this::saveTemplate));
        main.addView(button("Сохранить название выбранного здания", () ->
                saveTemplateNamed("id_" + selectedBuildingId, true)));
        main.addView(button("Сохранить уникальную деталь здания", () ->
                saveTemplateNamed("building_" + selectedBuildingId, false)));
        main.addView(text("Для названия выделяй только слово «Ратуша», «Таверна» и т. п. "
                + "Высота области должна быть достаточной для распознавания (обычно 25–40 пикселей). "
                + "Для уникальной детали выбирай отличительную часть здания, "
                + "но не общую рамку окна. Ранее обученные шаблоны сохраняются.",
                12, Color.DKGRAY));
        templateList = text("Сохранённых образцов пока нет", 12, Color.DKGRAY);
        main.addView(templateList);
        main.addView(space(16));

        main.addView(heading("Проверка и сценарий"));
        main.addView(button("4. Найти и нажать эту кнопку один раз", () -> {
            String name = nameField.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            new AlertDialog.Builder(this).setTitle("Подтвердить касание")
                    .setMessage("Через 5 секунд программа найдёт образец «" + name
                            + "» и один раз нажмёт на него ТОЛЬКО внутри Rise of Kingdoms. Продолжить?")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Запустить", (d, w) -> run(Arrays.asList(name)))
                    .show();
        }));
        main.addView(text("Сценарий: имена сохранённых кнопок через запятую (не более 6):", 13, Color.DKGRAY));
        stepsField = new EditText(this);
        stepsField.setSingleLine(true);
        stepsField.setHint("map, search, confirm");
        main.addView(stepsField);
        main.addView(button("Запустить сценарий (максимум 6 касаний)", () -> {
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
        main.addView(button("СТОП — отменить действия", () -> {
            AgentAccessibilityService svc = AgentAccessibilityService.instance();
            if (svc != null) svc.stopNow("Остановлено пользователем");
            else getSharedPreferences("agent", MODE_PRIVATE).edit().putBoolean("allowed", false).apply();
            refresh();
        }));
        main.addView(space(12));
        main.addView(text("Важно: это не самостоятельный ИИ, а прототип распознавания кнопок и сценариев. "
                + "Игра может заблокировать аккаунт за использование ботов. Программа не имеет доступа к интернету "
                + "и не обходит защитные механизмы игры.", 13, Color.rgb(117, 48, 28)));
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
        updateCatalogControls();
    }

    private void updateCatalogControls() {
        if (catalogSelectionView == null) return;
        for (Button b : catalogButtons) {
            String id=(String)b.getTag();
            BuildingCatalog.Entry entry=BuildingCatalog.get(id);
            boolean active=id.equals(selectedBuildingId);
            boolean title=new File(new File(getFilesDir(),"templates"),
                    entry.titleTemplate()+".png").isFile();
            boolean full=new File(new File(getFilesDir(),"templates"),
                    entry.featureTemplate()+".png").isFile();
            b.setText((active?"● ":"") + entry.label + (title?" ✓":full?" ·":""));
            b.setTextColor(active?Color.WHITE:Color.rgb(30,45,62));
            b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    active ? Color.rgb(39,95,153) : Color.rgb(221,233,242)));
        }
        BuildingCatalog.Entry current=BuildingCatalog.get(selectedBuildingId);
        File folder=new File(getFilesDir(),"templates");
        boolean hasTitle=new File(folder,current.titleTemplate()+".png").isFile();
        boolean hasDetail=new File(folder,current.featureTemplate()+".png").isFile()
                || new File(folder,current.id+".png").isFile();
        catalogSelectionView.setText("Выбрано: "+current.label
                +"\nНазвание: "+(hasTitle?"обучено ✓":"не обучено")
                +" • Деталь: "+(hasDetail?"сохранена":"не сохранена")
                +"\nСохраняй название отдельно — другие здания не должны его заменять.");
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
        super.onDestroy();
    }

    private void refresh() {
        boolean connected = AgentAccessibilityService.instance() != null;
        String status = getSharedPreferences("agent", MODE_PRIVATE)
                .getString("status", "Готово к настройке");
        statusView.setText((connected ? "Сервис: ВКЛЮЧЁН" : "Сервис: ВЫКЛЮЧЕН") + "\n" + status);
        screenView.setText(getSharedPreferences("agent", MODE_PRIVATE)
                .getString("screen_state", "Экран: ещё не проверен"));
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
        String history = prefs.getString("diagnostic_events", "");
        int end = history.indexOf('\n');
        if (end > 0) history = history.substring(0, end);
        diagnosticView.setText("Проверка: " + freshness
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
            }
        }
        updateTemplateList();
        updateCatalogControls();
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
