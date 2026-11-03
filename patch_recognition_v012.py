"""v0.1.2: normalize button-structure matching in the lower-left corner."""
from pathlib import Path
import sys

project = Path(sys.argv[1])
java = project / "app/src/main/java/com/rok/mobileagent"

def replace_once(source, old, new, file):
    if source.count(old) != 1:
        raise RuntimeError(f"{file}: expected exactly one matching location for {old[:65]!r}, got {source.count(old)}")
    return source.replace(old, new)

p = java / "PixelMatcher.java"
s = p.read_text(encoding="utf-8")
if "findBottomLeftButton(" in s:
    raise RuntimeError("matcher already patched")

extension = r'''
    /** Restrict city/map button recognition to the actual lower-left UI region.
     * Center-weighted contrast normalization is less affected by day/night tint
     * and the scene behind the button. No click occurs below the score cutoff. */
    public static Match findBottomLeftButton(int[] frame, int fw, int fh, int[] tpl, int tw, int th) {
        if (fw <= 0 || fh <= 0 || tw < 8 || th < 8 || tw > fw || th > fh
                || frame == null || tpl == null || frame.length < fw * fh || tpl.length < tw * th) {
            return null;
        }
        int minY = Math.max(0, Math.round(fh * .57f));
        int maxY = fh - th;
        int maxX = Math.min(fw - tw, Math.round(fw * .28f));
        if (maxX < 0 || minY > maxY) return null;
        final int N = 9;
        final int K = N * N;
        int[] px = new int[K], py = new int[K], ty = new int[K];
        double sumT = 0, sumT2 = 0;
        int k = 0;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                int xx = Math.round((.12f + .76f * i / (N - 1)) * (tw - 1));
                int yy = Math.round((.12f + .76f * j / (N - 1)) * (th - 1));
                px[k] = xx;
                py[k] = yy;
                int y = luminance(tpl[yy * tw + xx]);
                ty[k] = y;
                sumT += y;
                sumT2 += (double) y * y;
                k++;
            }
        }
        double varT = sumT2 - sumT * sumT / K;
        if (varT < 2500) return null;
        Match best = new Match(0, 0, -1f);
        for (int y = minY; y <= maxY; y++) {
            for (int x = 0; x <= maxX; x++) {
                double sumF = 0, sumF2 = 0, sumFT = 0;
                long colorDiff = 0;
                for (int z = 0; z < K; z++) {
                    int f = frame[(y + py[z]) * fw + x + px[z]];
                    int t = tpl[py[z] * tw + px[z]];
                    int v = luminance(f);
                    sumF += v;
                    sumF2 += (double) v * v;
                    sumFT += (double) v * ty[z];
                    colorDiff += Math.abs(((f >>> 16) & 255) - ((t >>> 16) & 255));
                    colorDiff += Math.abs(((f >>> 8) & 255) - ((t >>> 8) & 255));
                    colorDiff += Math.abs((f & 255) - (t & 255));
                }
                double varF = sumF2 - sumF * sumF / K;
                if (varF < 2500) continue;
                double normalized = (sumFT - sumF * sumT / K) / Math.sqrt(varF * varT);
                float color = 1f - colorDiff / (K * 3f * 255f);
                if (normalized < .80 || color < .63f) continue;
                float shape = (float) Math.max(0, Math.min(1, (normalized + 1) * .5));
                float score = .88f * shape + .12f * color;
                if (score > best.score) best = new Match(x, y, score);
            }
        }
        return best;
    }

    private static int luminance(int p) {
        return (((p >>> 16) & 255) * 77 + ((p >>> 8) & 255) * 150 + (p & 255) * 29) >>> 8;
    }
'''
i = s.rfind("}")
if i == -1:
    raise RuntimeError("Malformed PixelMatcher.java")
p.write_text(s[:i] + extension + s[i:], encoding="utf-8")

p = java / "ScreenMatcher.java"
s = p.read_text(encoding="utf-8")
s = replace_once(
    s,
    "    public static Result locate(Bitmap screen, Bitmap template) {\n",
    "    public static Result locate(Bitmap screen, Bitmap template) {\n"
    "        return locate(screen, template, false);\n"
    "    }\n\n"
    "    public static Result locate(Bitmap screen, Bitmap template, boolean bottomLeft) {\n",
    p)
s = replace_once(
    s,
    "            PixelMatcher.Match best = PixelMatcher.find(f, fw, fh, t, tw, th);\n",
    "            PixelMatcher.Match best = bottomLeft\n"
    "                    ? PixelMatcher.findBottomLeftButton(f, fw, fh, t, tw, th)\n"
    "                    : PixelMatcher.find(f, fw, fh, t, tw, th);\n",
    p)
p.write_text(s, encoding="utf-8")

p = java / "AgentAccessibilityService.java"
s = p.read_text(encoding="utf-8")
s = replace_once(
    s,
    "ScreenMatcher.locate(bitmap, tpl)",
    'ScreenMatcher.locate(bitmap, tpl, target.equals("map") || target.equals("city"))',
    p)
p.write_text(s, encoding="utf-8")

print("Applied RoK Mobile Agent v0.1.2 bottom-left illumination-resistant matching")
