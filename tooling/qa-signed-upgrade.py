#!/usr/bin/env python3
"""On an isolated test AVD, test the exact public-to-signed-candidate upgrade, then a synthetic Java crash."""
import pathlib, re, subprocess, time, xml.etree.ElementTree as ET

PKG = "es.koalasan.ondarafm"
ACTIVITY = PKG + "/com.buddyapps.ondarafm.MainActivity"
ART = pathlib.Path("upgrade-results")
ART.mkdir(exist_ok=True)
def adb(*args, check=True):
    p = subprocess.run(["adb", *args], text=True, capture_output=True, timeout=90)
    if check and p.returncode:
        raise RuntimeError(f"adb {args}: {p.stdout} {p.stderr}")
    return p.stdout.strip()
def ui():
    adb("shell", "uiautomator", "dump", "/sdcard/ondara-test.xml")
    s = adb("shell", "cat", "/sdcard/ondara-test.xml")
    (ART / "last-ui.xml").write_text(s)
    return list(ET.fromstring(s).iter("node"))
def visible(labels, desc=False, require_switch=False):
    for n in ui():
        value = n.get("content-desc", "") if desc else n.get("text", "")
        if value in labels or (not desc and any(x in value for x in labels)):
            if not require_switch or n.get("checkable") == "true":
                return n
    return None
def tap(n):
    x1,y1,x2,y2 = map(int,re.findall(r"\d+", n.get("bounds","")))
    assert x2>x1 and y2>y1, n.attrib
    adb("shell","input","tap",str((x1+x2)//2),str((y1+y2)//2))
    time.sleep(1)
def wait_node(labels, wait=25, desc=False, require_switch=False):
    end=time.monotonic()+wait
    while time.monotonic()<end:
        try:
            n=visible(labels,desc,require_switch)
            if n is not None: return n
        except (RuntimeError,ET.ParseError): pass
        time.sleep(1)
    raise RuntimeError(f"not visible: {labels}")
def press(labels): tap(wait_node(labels))
def launch():
    adb("shell","am","start","-W","-n",ACTIVITY)
    time.sleep(3)
def screenshot(name):
    with (ART / (name+".png")).open("wb") as w:
        subprocess.run(["adb","exec-out","screencap","-p"],stdout=w,check=True)
    (ART / (name+".xml")).write_text(adb("shell","cat","/sdcard/ondara-test.xml",check=False))
def swipe():
    a=adb("shell","wm","size")
    nums=re.findall(r"(\d+)x(\d+)",a)
    w,h=map(int,nums[-1])
    if w>h: w,h=h,w
    adb("shell","input","swipe",str(w//2),str(int(h*.72)),str(w//2),str(int(h*.35)),"420")
    time.sleep(1)
def open_normal():
    # First launch may trigger an Android educational overlay or unrelated launcher ANR.
    for _ in range(12):
        n=visible(["Got it","Entendido","Don’t allow","Don\'t allow","No permitir","Close app","Cerrar aplicación"])
        if n is not None and n.get("package") != PKG:
            tap(n); launch(); continue
        n=visible(["Exit car mode","Salir del modo coche","Salir del modo auto"])
        if n is not None: tap(n);time.sleep(3);continue
        n=visible(["Settings","Ajustes"])
        if n is not None and n.get("package")==PKG: return
        launch()
    raise RuntimeError("Unable to reach normal app navigation")
def find_switch(label):
    for _ in range(7):
        n=visible(label,desc=True,require_switch=True)
        if n is not None: return n
        swipe()
    raise RuntimeError(f"missing switch {label}")
def version():
    return adb("shell","dumpsys","package",PKG)
def identity(v,expected):
    assert re.search(r"versionCode="+str(expected)+r"\b",v), v
    uid=re.search(r"userId=(\d+)",v) or re.search(r"appId=(\d+)",v)
    ti=re.search(r"firstInstallTime=([^\r\n]+)",v)
    assert uid and ti
    return (uid.group(1),ti.group(1).strip())
def switch_checked(labels):
    return find_switch(labels).get("checked")
adb("shell","wm","size","720x1280")
adb("shell","wm","density","240")
for setting in ("window_animation_scale","transition_animation_scale","animator_duration_scale"):
    adb("shell","settings","put","global",setting,"0")
adb("shell","settings","put","system","accelerometer_rotation","0")
adb("shell","settings","put","system","user_rotation","0")
adb("shell","svc","wifi","disable")
adb("shell","svc","data","disable")
print(adb("install","previous.apk"),flush=True)
before=version(); old_identity=identity(before,29)
assert "versionName=0.4.20" in before
launch(); open_normal()
press(["Settings","Ajustes"])
car_labels=["Always open in car mode","Abrir siempre en modo coche"]
keep_labels=["Keep screen on","Mantener pantalla encendida"]
n=find_switch(keep_labels); assert n.get("checked")=="false",n.attrib
tap(n); assert switch_checked(keep_labels)=="true"
n=find_switch(car_labels); assert n.get("checked")=="true",n.attrib
tap(n); assert switch_checked(car_labels)=="false"
screenshot("01-old-preferences")
time.sleep(2)
adb("shell","am","force-stop",PKG)
print(adb("install","--no-incremental","-r","candidate/OndaraFM-0.4.21.apk"),flush=True)
after=version(); assert identity(after,30)==old_identity
assert "versionName=0.4.21" in after
launch(); open_normal()
assert visible(["Exit car mode","Salir del modo coche"]) is None
press(["Settings","Ajustes"])
assert switch_checked(keep_labels)=="true"
assert switch_checked(car_labels)=="false"
screenshot("02-upgrade-preserved-preferences")
print("Confirmed in-place 0.4.20 -> 0.4.21; install identity and two settings persisted",flush=True)
adb("shell","input","keyevent","KEYCODE_BACK")
old_pid=adb("shell","pidof",PKG)
assert old_pid
adb("logcat","-c","-b","crash",check=False)
print(adb("shell","am","crash","--user","0",PKG),flush=True)
for _ in range(30):
    if old_pid!=adb("shell","pidof",PKG,check=False): break
    time.sleep(1)
else: raise RuntimeError("Synthetic Java crash did not terminate old process")
crashlog=adb("logcat","-d","-b","crash",check=False)
(ART/"synthetic-crash-log.txt").write_text(crashlog)
assert "FATAL EXCEPTION" in crashlog and PKG in crashlog and "shell-induced crash" in crashlog
print("Confirmed real fatal Java exception and process termination",flush=True)
# This isolated Google APIs AVD holds only synthetic QA data; verify the exact private record.
print("Test-only adb root:",adb("root",check=False),flush=True)
adb("wait-for-device")
record_path="/data/user/0/"+PKG+"/shared_prefs/ondara_crash_v1.xml"
first=adb("shell","cat",record_path,check=False)
(ART/"synthetic-record-before-reopen.xml").write_text(first)
assert "last_crash" in first and "RemoteServiceException" in first and "shell-induced crash" not in first
try:
    n=visible(["Close app","Cerrar aplicación"])
    if n is not None: tap(n)
except (RuntimeError,ET.ParseError): pass
launch()
banner=["The app closed unexpectedly","La app se cerró inesperadamente"]
# A crash may restore the last landscape configuration. The report must stay hidden while driving.
if visible(["Exit car mode","Salir del modo coche"]) is not None:
    assert visible(banner) is None
    print("Confirmed crash notice stays hidden in car mode",flush=True)
open_normal()
second=adb("shell","cat",record_path,check=False)
(ART/"synthetic-record-after-reopen.xml").write_text(second)
assert "last_crash" in second and "RemoteServiceException" in second and "shell-induced crash" not in second
print("Confirmed sanitized crash record survives actual app process restart",flush=True)
wait_node(banner,wait=45); screenshot("03-crash-recovered")
press(["Review report","Revisar informe"])
wait_node(["Crash:","Cierre inesperado"],wait=15)
xml=(ART/"last-ui.xml").read_text()
assert "es.koalasan.ondarafm" in xml and "0.4.21 (30)" in xml,xml[:4096]
assert "shell-induced crash" not in xml
assert "Nothing is sent automatically" in xml or "No se envía nada automáticamente" in xml
screenshot("04-sanitized-report")
press(["Discard report","Descartar diagnóstico"])
# The review dialog has closed; verify the prompt disappears and stays absent across process restart.
assert visible(banner) is None
adb("shell","am","force-stop",PKG)
launch(); open_normal()
assert visible(banner) is None
final=adb("shell","cat",record_path,check=False)
(ART/"synthetic-record-after-discard.xml").write_text(final)
assert "last_crash" not in final
screenshot("05-discarded")
print("Confirmed synthetic uncaught crash recovered on reopening, sanitized report and persistent discard",flush=True)
