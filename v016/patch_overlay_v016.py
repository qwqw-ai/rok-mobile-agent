"""Add opt-in on-game Accessibility overlay to v0.1.5 project."""
from pathlib import Path
import sys

root = Path(sys.argv[1])
java = root/"app/src/main/java/com/rok/mobileagent"
(java/"FloatingPanel.java").write_text(Path("v016/FloatingPanel.java").read_text(encoding="utf8"), encoding="utf8")

def replace_once(path, old, new):
    s = path.read_text(encoding="utf8")
    if s.count(old) != 1:
        raise RuntimeError(f"Expected 1 anchor at {path}: got {s.count(old)}: {old[:60]}")
    path.write_text(s.replace(old, new), encoding="utf8")

svc = java/"AgentAccessibilityService.java"
replace_once(svc, '    private String lastForegroundPackage = "";',
    '    private String lastForegroundPackage = "";\n    private FloatingPanel floatingPanel;')
replace_once(svc, '        status("Сервис специальных возможностей активен");',
    '''        status("Сервис специальных возможностей активен");
        floatingPanel = new FloatingPanel(this);
        handler.postDelayed(() -> {
            if (floatingPanel != null) floatingPanel.sync(onGame());
        }, 700);''')
replace_once(svc,
    '''            lastForegroundPackage = event.getPackageName().toString();
        }
    }
''',
    '''            lastForegroundPackage = event.getPackageName().toString();
            if (floatingPanel != null) floatingPanel.sync(onGame());
        }
    }

    public void setFloatingPanelEnabled(boolean enabled) {
        if (floatingPanel != null) floatingPanel.enable(enabled);
    }
''')
replace_once(svc,
    '''    @Override public void onDestroy() {
        stopNow("Сервис отключён");''',
    '''    @Override public void onDestroy() {
        if (floatingPanel != null) { floatingPanel.remove(); floatingPanel = null; }
        stopNow("Сервис отключён");''')

replace_once(svc,
    '''    private void grabScreen(FrameReady onReady, FrameError onError) {
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
''',
    '''    private void grabScreen(FrameReady onReady, FrameError onError) {
        // Hide the overlay so it never becomes part of the image matcher input.
        final boolean hidden = floatingPanel != null && floatingPanel.suspend();
        handler.postDelayed(() -> {
          try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
''')
replace_once(svc,
    '''                    finally { buffer.close(); }
                }
                @Override public void onFailure(int errorCode) {
                    onError.accept("код Android " + errorCode);
                }
            });
        } catch (Exception e) { onError.accept(e.getMessage()); }
    }
''',
    '''                    finally {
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
''')
activity=java/"MainActivity.java"
replace_once(activity,
    '''        main.addView(statusView);
        main.addView(space(8));''',
    '''        main.addView(statusView);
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
        main.addView(text("Нажми RoK поверх игры, чтобы открыть меню: "
                + "снимок, определение экрана, СТОП и возвращение в приложение. "
                + "Кнопку можно перетаскивать. Работает только с включённым сервисом "
                + "и скрывается вне игры.", 12, Color.DKGRAY));
        main.addView(space(12));''')
print("Floating panel 0.1.6 patched")
