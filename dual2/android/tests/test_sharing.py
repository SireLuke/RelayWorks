"""Run against a dedicated English Android emulator with the app and instrumentation APK installed."""
import argparse
import json
import re
import subprocess
import time
from pathlib import Path
import xml.etree.ElementTree as ET

parser=argparse.ArgumentParser()
parser.add_argument("--serial",required=True)
parser.add_argument("--adb",default="adb")
args=parser.parse_args()
adb=[args.adb,"-s",args.serial]
def shell(*argv):
    return subprocess.check_output(adb+["shell",*argv],text=True).strip()
assert shell("getprop","ro.kernel.qemu")=="1","Use a dedicated emulator."
shell("am","force-stop","dev.dual2.council")
shell("run-as","dev.dual2.council","rm","-f","files/upload-stage")
proc=subprocess.Popen(adb+["shell","am","instrument","-w","-e","phase","share","dev.dual2.council.test/dev.dual2.council.Probe"],stdout=subprocess.PIPE,text=True)
for index in range(1,4):
    for attempt in range(80):
        r=subprocess.run(adb+["shell","run-as","dev.dual2.council","cat","files/upload-stage"],capture_output=True,text=True)
        if r.stdout.strip()==f"export-{index}":break
        if proc.poll() is not None:raise RuntimeError(proc.stdout.read())
        time.sleep(.18)
    else:raise RuntimeError("Export dialog timeout")
    time.sleep(.6)
    shell("uiautomator","dump","/data/local/tmp/dual2-share.xml")
    nodes=ET.fromstring(shell("cat","/data/local/tmp/dual2-share.xml")).findall(".//node")
    save=next(n for n in nodes if n.get("text","").lower()=="save")
    l,t,r,b=map(int,re.findall(r"\d+",save.get("bounds")))
    shell("input","tap",str((l+r)//2),str((t+b)//2))
out=proc.communicate(timeout=30)[0]
assert "PASS selection" in out,out
for ext in ["txt","md","json"]:
    files=shell("find","/storage/emulated/0/Download","-name",f"Dual2-ChatGPT.{ext}").splitlines()
    assert files,ext
    data=shell("cat",files[0])
    if ext=="json":assert json.loads(data)["text"]=="Evidence seat 1"
    else:assert "Evidence seat 1" in data
out+="PASS exported TXT, Markdown and JSON contain the approved text on disk.\n"
print(out)
(Path(__file__).resolve().parents[1]/"sharing-fixture.txt").write_text(out)
