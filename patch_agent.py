"""Apply match retries and optional night button templates to RoK Mobile Agent 0.1."""
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text(encoding='utf-8')
changes = [
('''    private void executeStep(int index, int local) {
        if (!stillAllowed(local)) return;''',
 '''    private void executeStep(int index, int local) {
        executeStep(index, local, 0);
    }

    private void executeStep(int index, int local, int attempt) {
        if (!stillAllowed(local)) return;'''),
('''                Bitmap tpl = BitmapFactory.decodeFile(templateFile(target).getAbsolutePath());
                if (tpl == null) { finish("Образец повреждён: " + target); return; }
                ScreenMatcher.Result result;
                try { result = ScreenMatcher.locate(bitmap, tpl); }
                finally { tpl.recycle(); }
                if (result == null || result.score < MIN_SCORE) {
                    finish("Не нашёл «" + target + "» (порог " + MIN_SCORE + ", оценка "''',
 '''                // Try the original button, then a separately saved night variant.
                ScreenMatcher.Result result = null;
                String[] variants = new String[] { target, target + "_night" };
                for (String variant : variants) {
                    File templatePath = templateFile(variant);
                    if (!templatePath.exists()) continue;
                    Bitmap tpl = BitmapFactory.decodeFile(templatePath.getAbsolutePath());
                    if (tpl == null) continue;
                    try {
                        ScreenMatcher.Result candidate = ScreenMatcher.locate(bitmap, tpl);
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
                    finish("Не нашёл «" + target + "» (порог " + MIN_SCORE + ", оценка "'''),
('''                        handler.postDelayed(() -> executeStep(index + 1, local), 1700);''',
 '''                        handler.postDelayed(() -> executeStep(index + 1, local), 3000);'''),
]
for old, new in changes:
    matches = source.count(old)
    if matches != 1:
        raise RuntimeError(f"Expected one matching code location, got {matches}: {old[:60]}")
    source = source.replace(old, new)
path.write_text(source, encoding='utf-8')
print("RoK agent robustness patch applied")
