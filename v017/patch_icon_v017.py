"""v0.1.7: install a unique castle-and-assistant launcher icon and polish header."""
from pathlib import Path
import sys

root=Path(sys.argv[1])
manifest=root/"app/src/main/AndroidManifest.xml"
s=manifest.read_text(encoding="utf-8")
needle='    <application\n'
if s.count(needle)!=1:
    raise RuntimeError("Expected one application manifest element")
s=s.replace(needle, needle+'        android:icon="@drawable/ic_launcher"\n',1)
manifest.write_text(s,encoding="utf-8")

res=root/"app/src/main/res/drawable"
res.mkdir(parents=True,exist_ok=True)
(res/"ic_launcher.xml").write_text(Path("v017/ic_launcher.xml").read_text(encoding="utf-8"),encoding="utf-8")

activity=root/"app/src/main/java/com/rok/mobileagent/MainActivity.java"
s=activity.read_text(encoding="utf-8")
old="Первый прототип • работает локально • без root и ChatGPT"
new="Независимый игровой помощник • локально • без root и ChatGPT"
if s.count(old)!=1:
    raise RuntimeError("Missing expected UI subtitle")
activity.write_text(s.replace(old,new),encoding="utf-8")

panel=root/"app/src/main/java/com/rok/mobileagent/FloatingPanel.java"
s=panel.read_text(encoding="utf-8")
if s.count("RoK Mobile Agent 0.1.6")!=1:
    raise RuntimeError("Missing overlay version title")
panel.write_text(s.replace("RoK Mobile Agent 0.1.6","RoK Mobile Agent 0.1.7"),encoding="utf-8")
print("v0.1.7 original shield launcher icon and UI polish applied")
