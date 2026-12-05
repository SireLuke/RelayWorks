import subprocess, time, re, xml.etree.ElementTree as ET
from pathlib import Path
import argparse, tempfile
parser=argparse.ArgumentParser(description="Run on a dedicated English-language Android emulator with no personal data.")
parser.add_argument("--serial",required=True)
parser.add_argument("--adb",default="adb")
args=parser.parse_args()
d=Path(__file__).resolve().parents[1]
scratch=tempfile.TemporaryDirectory()
adb=[args.adb,"-s",args.serial]
if subprocess.check_output(adb+["shell","getprop","ro.kernel.qemu"],text=True).strip()!="1":
    raise SystemExit("This fixture is for a dedicated emulator.")
def run(*args):
    return subprocess.check_output(adb+list(args),text=True,stderr=subprocess.STDOUT)
def shell(*args): return run("shell",*args)
def nodes(): 
    shell("uiautomator","dump","/data/local/tmp/dual2-v02-tree.xml")
    return ET.fromstring(shell("cat","/data/local/tmp/dual2-v02-tree.xml")).findall(".//node")
def find(ns,name):
    return next((n for n in ns if name.casefold() in (n.get("text","").casefold(),n.get("content-desc","").casefold())),None)
def press(n,long=False):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")))
    x,y=str((x1+x2)//2),str((y1+y2)//2)
    shell("input","swipe",x,y,x,y,"800") if long else shell("input","tap",x,y)
def stage(want):
    for _ in range(180):
        r=subprocess.run(adb+["shell","run-as","dev.dual2.council","cat","files/upload-stage"],capture_output=True,text=True)
        if r.stdout.strip().startswith(want+":"):
            _,x,y=r.stdout.strip().split(":")
            shell("input","tap",x,y)
            time.sleep(.7)
            return
        if proc.poll() is not None:raise RuntimeError(proc.stdout.read())
        time.sleep(.2)
    raise RuntimeError("missing stage "+want)
def files():
    ns=nodes()
    if find(ns,"dual2-alpha.txt") is None:
        drawer=find(ns,"Show roots") 
        if drawer is None:drawer=find(ns,"Show navigation drawer")
        if drawer is not None:
            press(drawer);ns=nodes()
            dl=find(ns,"Downloads")
            if dl is not None:press(dl);ns=nodes()
    if find(ns,"dual2-alpha.txt") is None:raise RuntimeError(str([(n.get("text"),n.get("content-desc")) for n in ns if n.get("text") or n.get("content-desc")]))
    return ns
print(run("install","-r",str(d/"app/build/outputs/apk/debug/app-debug.apk")))
print(run("install","-r",str(d/"app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk")))
for name in ["alpha","beta"]:
    path=Path(scratch.name)/f"dual2-{name}.txt";path.write_text(name)
    print(run("push",str(path),"/sdcard/Download/"+path.name))
shell("input","keyevent","KEYCODE_WAKEUP")
shell("wm","dismiss-keyguard")
shell("am","force-stop","dev.dual2.council")
shell("am","force-stop","com.google.android.documentsui")
shell("input","keyevent","KEYCODE_HOME")
shell("run-as","dev.dual2.council","rm","-f","files/upload-stage")
proc=subprocess.Popen(adb+["shell","am","instrument","-w","-e","phase","uploads","dev.dual2.council.test/dev.dual2.council.Probe"],stdout=subprocess.PIPE,text=True)

stage("cancel");time.sleep(.4);shell("input","keyevent","4")
shell("run-as","dev.dual2.council","touch","files/picker-ack-cancel")
stage("single");ns=files();press(find(ns,"dual2-alpha.txt"))
shell("run-as","dev.dual2.council","touch","files/picker-ack-single")
stage("multiple");ns=files();press(find(ns,"dual2-alpha.txt"),True);press(find(ns,"dual2-beta.txt"))
ns=nodes();button=find(ns,"Open")
if button is None:button=find(ns,"Select")
if button is None:raise RuntimeError("Missing multi-select confirmation "+str([(n.get("text"),n.get("content-desc")) for n in ns if n.get("text") or n.get("content-desc")]))
press(button)
shell("run-as","dev.dual2.council","touch","files/picker-ack-multiple")
out=proc.communicate(timeout=55)[0];print(out)
assert "PASS uploads" in out
(d/"upload-verification.txt").write_text(out)


