"""Sets up the test APK on an emulator, opens the screens of the direct sensor and saves a picture of each.

The helpers and the setup come from .github/mock-devices/walk.py. The setup follows
app/src/androidTest/.../SetupWizardE2ETest.kt, but it drives the real APK from outside.
Usage: walk.py <apk> <out dir> [steps, by name]. For the review only, drop it before a merge.
"""
import pathlib
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
# The names of some steps, when only these are wanted
ONLY = [s.strip() for s in "".join(sys.argv[3:]).split(",") if s.strip()]
PKG = "info.nightscout.androidaps.sensortest"
OUT.mkdir(parents=True, exist_ok=True)
START = time.time()
counter = 0
seen_texts = {}


def log(*a):
    line = f"[{int(time.time() - START):5d}s] " + " ".join(str(x) for x in a)
    print(line, flush=True)
    with open(OUT / "walk.log", "a") as f:
        f.write(line + "\n")


def adb(*args, timeout=60, binary=False):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
        return r.stdout if binary else (r.stdout + r.stderr).decode(errors="replace")
    except subprocess.TimeoutExpired:
        return b"" if binary else ""


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


# ---- strings: the label of a key in the language of the phone ----
STR = {"en": {}, "uk": {}}
for lang, folder in (("en", "values"), ("uk", "values-uk-rUA")):
    for f in pathlib.Path(".").glob(f"**/src/*/res/{folder}/strings.xml"):
        if "build" in f.parts or "wear" in f.parts:
            continue
        for s in ET.parse(f).getroot().iter("string"):
            text = "".join(s.itertext()).strip().strip('"')
            STR[lang].setdefault(s.get("name"), re.sub(r"\\(['\"@?])", r"\1", text).replace("\\n", "\n"))
LANG = "en"


def L(key):
    return STR[LANG].get(key) or STR["en"].get(key) or key


# ---- UI tree ----
class Node:
    def __init__(self, e):
        self.text = e.get("text") or ""
        self.desc = e.get("content-desc") or ""
        self.cls = e.get("class") or ""
        self.pkg = e.get("package") or ""
        self.clickable = e.get("clickable") == "true"
        self.enabled = e.get("enabled") == "true"
        self.scrollable = e.get("scrollable") == "true"
        self.b = tuple(map(int, re.findall(r"-?\d+", e.get("bounds", "[0,0][0,0]"))))
        self.kids = list(e)
        self.e = e

    @property
    def center(self):
        return (self.b[0] + self.b[2]) // 2, (self.b[1] + self.b[3]) // 2

    def label(self):
        parts = [x.get("text") or x.get("content-desc") for x in self.e.iter()]
        return " | ".join(p for p in parts if p)[:90]


last_xml = ""


def tree():
    global last_xml
    for _ in range(6):
        out = adb("exec-out", "uiautomator dump /dev/tty", timeout=25)
        i, j = out.find("<?xml"), out.rfind("</hierarchy>")
        if i >= 0 and j > 0:
            last_xml = out[i:j + 12]
            try:
                return [Node(e) for e in ET.fromstring(last_xml).iter("node")]
            except ET.ParseError:
                pass
        time.sleep(0.7)
    return []


def match(nodes, label, contains=False):
    want = label.casefold()
    for get in (lambda n: n.text, lambda n: n.desc):
        hits = [n for n in nodes if (want in get(n).casefold() if contains else want == get(n).casefold())]
        if hits:
            return hits
    return []


def tap_node(n):
    x, y = n.center
    sh(f"input tap {x} {y}")
    time.sleep(0.8)


PERMISSIONS = ("Потрібні дозволи", "Permissions Required")


def close_permissions(nodes):
    """The sheet with the permissions comes by itself a moment after the main screen, as no AAPS folder is chosen."""
    if any(match(nodes, p) for p in PERMISSIONS):
        back()
        return True
    return False


def wait(label, timeout=20, contains=False):
    end = time.time() + timeout
    while time.time() < end:
        nodes = tree()
        hits = match(nodes, label, contains)
        if hits:
            return hits
        if close_permissions(nodes):
            continue
        time.sleep(0.4)
    return []


def tap(label, timeout=20, contains=False, lowest=False):
    hits = wait(label, timeout, contains)
    if not hits:
        raise RuntimeError(f"not found: {label!r}; on screen: {[n.text or n.desc for n in tree() if n.text or n.desc][:40]}")
    tap_node(max(hits, key=lambda n: n.center[1]) if lowest else hits[0])


def back():
    sh("input keyevent 4")
    time.sleep(0.8)


def keyboard_up():
    return "mInputShown=true" in sh("dumpsys input_method | grep mInputShown")


def hide_keyboard():
    if keyboard_up():
        back()


def size():
    m = re.findall(r"(\d+)x(\d+)", sh("wm size"))
    return tuple(map(int, m[-1]))


def swipe_up(part=0.55):
    w, h = size()
    sh(f"input swipe {w // 2} {int(h * 0.75)} {w // 2} {int(h * (0.75 - part))} 450")
    time.sleep(0.9)


def shot(name):
    global counter
    counter += 1
    stem = f"{counter:03d}_{re.sub(r'[^0-9A-Za-zА-Яа-яІіЇїЄєҐґ]+', '-', name)[:60].strip('-')}"
    png = adb("exec-out", "screencap -p", timeout=40, binary=True)
    (OUT / f"{stem}.png").write_bytes(png)
    (OUT / f"{stem}.xml").write_text(last_xml)
    log("shot", stem)


def texts(nodes):
    return tuple((n.text, n.desc) for n in nodes if (n.text or n.desc) and n.pkg == PKG)


def settle(limit=8):
    """Waits until the screen says the same twice, so that an opening sheet is not caught half way."""
    before = None
    end = time.time() + limit
    while time.time() < end:
        now = [(n.text, n.desc, n.b) for n in tree() if n.text or n.desc]
        if now and now == before:
            return
        before = now
        time.sleep(0.5)


def shot_all(name, max_pages=6):
    """The whole screen: a picture, then scroll until nothing new shows up."""
    settle()
    before = texts(tree())
    shot(name)
    pages = 1
    while pages < max_pages and any(n.scrollable for n in tree()):
        swipe_up()
        settle(4)
        now = texts(tree())
        if now == before:
            break
        before = now
        pages += 1
        shot(f"{name}_p{pages}")
    return pages


def alive():
    if not sh(f"pidof {PKG}").strip():
        log("!! the app is not running, starting it again")
        launch()


def launch():
    sh(f"am start -n {PKG}/app.aaps.ComposeMainActivity")
    time.sleep(4)


def on_main(nodes, lang=None):
    """The main screen is the bottom bar with no Back arrow over it. The Manage page has one."""
    s = STR[lang] if lang else {"statistics": L("statistics"), "back": L("back")}
    return bool(match(nodes, s["statistics"]) and match(nodes, s["manage"] if lang else L("manage"))) and not match(nodes, s["back"])


def home():
    """Back to the main screen."""
    for _ in range(8):
        nodes = tree()
        if on_main(nodes) or on_main(nodes, "en"):
            if not match(nodes, "Close sheet") and not match(nodes, "Закрити аркуш"):
                return True
            back()
            continue
        if nodes and not any(n.pkg == PKG for n in nodes):
            launch()
            continue
        hide_keyboard()
        back()
        for word in ("discard", "Discard", "Відхилити", "Не зберігати"):
            hits = match(tree(), word)
            if hits:
                tap_node(hits[0])
    alive()
    launch()
    return False


def scroll_top():
    w, h = size()
    for _ in range(4):
        sh(f"input swipe {w // 2} {int(h * 0.35)} {w // 2} {int(h * 0.85)} 120")
    time.sleep(0.7)


# ---- setup ----
def next_to(marker):
    for _ in range(5):
        nodes = tree()
        if match(nodes, "Close sheet"):
            back()
        tap("Next")
        if wait(marker, 6):
            return
    raise RuntimeError(f"wizard did not reach {marker!r}: {[n.text for n in tree() if n.text][:40]}")


def fields():
    return [n for n in tree() if n.cls == "android.widget.EditText"]


def type_in(index, value):
    for _ in range(3):
        end = time.time() + 15
        while time.time() < end and len(fields()) <= index:
            time.sleep(0.4)
        tap_node(fields()[index])
        sh("input keyevent 123")
        sh("input keyevent 67 67 67 67 67 67 67 67")
        sh(f"input text {value}")
        time.sleep(0.4)
        hide_keyboard()
        now = fields()
        if len(now) > index and (now[index].text == value or "•" in now[index].text):
            return


def scroll_find(label, contains=False, tries=14):
    for _ in range(tries):
        nodes = tree()
        hits = match(nodes, label, contains)
        if hits:
            return hits[0]
        if close_permissions(nodes):
            continue
        swipe_up(0.4)
    raise RuntimeError(f"not found by scrolling: {label!r}")


def pick(label):
    tap_node(scroll_find(label))
    time.sleep(1)


def setup():
    log(adb("install", "-r", "-g", APK, timeout=300).strip())
    for p in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        sh(f"settings put global {p} 0")
    sh("settings put global heads_up_notifications_enabled 0")
    sh(f"dumpsys deviceidle whitelist +{PKG}")
    launch()
    for _ in range(30):
        nodes = tree()
        if match(nodes, "Close sheet"):
            back()
        if match(nodes, "Next"):
            break
        time.sleep(1)
    shot("wizard welcome")
    next_to("End User License Agreement")
    tap_node(scroll_find("I understand and agree"))
    next_to("Permissions")
    shot("wizard permissions")
    try:
        choose_folder()
    except Exception as e:  # only the made up Dexcom needs it
        log("!! no folder:", repr(e))
        shot("FAILED folder")
        for _ in range(4):
            if match(tree(), "Next"):
                break
            back()
    next_to("Master password")
    tap("Set")
    for _ in range(3):
        tap("Master password", lowest=True)
        if len(fields()) >= 2:
            break
    type_in(0, "aaps")
    type_in(1, "aaps")
    hide_keyboard()
    tap("OK")
    tap("Back")
    next_to("Units")
    tap("mmol/L")
    next_to("Display Settings")
    next_to("Communication")
    next_to("Client control")
    next_to("Who is using this phone?")
    next_to("Patient type")
    tap("Adult")
    next_to("Insulin")
    next_to("BG Source")
    pick(STR["en"]["native_cgm"])
    shot("wizard sensor picked")
    next_to("Profile")
    for _ in range(4):
        tap("Profile", lowest=True)
        if wait("Add new profile", 5):
            break
    tap("Add new profile")
    wait("ISF")
    type_in(0, "10")
    tap("ISF")
    type_in(0, "2.8")
    tap("BAS")
    type_in(0, "0.8")
    tap("TARG")
    type_in(0, "5.5")
    type_in(1, "6")
    shot("wizard profile")
    tap("Save")
    tap("Close")
    back()
    next_to("Profile switch")
    tap("Do Profile Switch")
    tap("Select Insulin")
    tap("Novorapid", contains=True)
    tap("Activate", lowest=True)
    tap("OK")
    time.sleep(3)
    for _ in range(4):
        if wait("Next", 3):
            break
        back()
    next_to("Pump")
    pick(STR["en"]["virtual_pump"])
    shot("wizard pump picked")
    next_to("APS")
    next_to("Sensitivity detection")
    for _ in range(4):
        nodes = tree()
        if match(nodes, "FINISH"):
            break
        tap("Next")
        time.sleep(1)
    tap("FINISH")
    time.sleep(6)
    log("setup finished, main screen:", home())


def set_system(lang=None, dark=None, font=None, density=None):
    global LANG
    if dark is not None:
        sh(f"cmd uimode night {'yes' if dark else 'no'}")
    if font is not None:
        sh(f"settings put system font_scale {font}")
    if density is not None:
        sh(f"wm density {density}")
    if lang is not None:
        tag = "uk-UA" if lang == "uk" else "en-US"
        log("root:", adb("root").strip())
        time.sleep(3)
        adb("wait-for-device")
        sh(f"settings put system system_locales {tag}")
        sh(f"setprop persist.sys.locale {tag}")
        sh("setprop persist.sys.language ''; setprop persist.sys.country ''")
        adb("reboot")
        time.sleep(15)
        adb("wait-for-device", timeout=180)
        for _ in range(120):
            if sh("getprop sys.boot_completed").strip() == "1" and "package:" in sh("pm list packages android"):
                break
            time.sleep(2)
        time.sleep(15)
        sh("input keyevent 82")
        sh("wm dismiss-keyguard")
    launch()
    time.sleep(8)
    if lang is not None:
        # The first start after a reboot is slow, and the sheet with the permissions comes over the main screen
        # On a small screen the picture of the screen can take a long time, so the limit is a time and not a count
        end = time.time() + 240
        while time.time() < end:
            nodes = tree()
            if on_main(nodes, lang) or match(nodes, "Закрити аркуш"):
                LANG = lang
                break
            if on_main(nodes, "en"):
                break
            time.sleep(2)
        else:
            # Something of the system is over the app. The phone has the language now, so the app has it as well.
            log("the app was not seen, on screen:", [(n.pkg, n.text or n.desc) for n in nodes if n.text or n.desc][:10])
            LANG = lang
        log("language of the app:", LANG, "| phone:", sh("getprop persist.sys.locale").strip(), sh("settings get system system_locales").strip())
    home()


def open_manage():
    tap(L("manage"), lowest=True)
    time.sleep(0.8)


def open_manage_item(key):
    open_manage()
    tap_node(scroll_find(L(key)))
    time.sleep(1)


def open_category(key):
    open_manage_item("nav_configuration")
    tap_node(scroll_find(L(key)))
    time.sleep(1)


# ---- the sensor ----
def step(name, work):
    if ONLY and name not in ONLY:
        return
    log("==", name)
    try:
        work()
    except Exception as e:  # one broken step must not end the walk
        log("!!", name, "failed:", repr(e))
        log(traceback.format_exc())
        shot(f"FAILED {name}")


def open_sensor():
    home()
    scroll_top()
    tap_node(scroll_find(L("sensor_label")))
    time.sleep(2)


def choose_folder():
    """The AAPS folder with the file that makes AAPS emulate Dexcom sensors, picked in the file manager of the phone."""
    sh("mkdir -p /sdcard/AAPS/extra && echo 1 > /sdcard/AAPS/extra/emulate_dexcom_g7")
    row = wait("AAPS Directory")[0]
    grant = min(match(tree(), "Grant"), key=lambda n: abs(n.center[1] - row.center[1]))
    tap_node(grant)
    time.sleep(3)
    shot("folder picker")
    if not match(tree(), "AAPS"):
        for name in ("Show roots", "Sdk_gphone64_x86_64", "sdk_gphone64_x86_64"):
            hits = match(tree(), name)
            if hits:
                tap_node(hits[0])
                time.sleep(1)
    tap("AAPS")
    time.sleep(1)
    tap("USE THIS FOLDER")
    tap("ALLOW")
    time.sleep(3)
    shot("folder picked")


# Codes no real sensor has. The drivers only have to take them.
CODES = (
    ("Medtrum Nano", ("1A2B3C4D",), None),
    ("Accu-Chek SmartGuide", ("0104015630982343112512011726120121AB123456789", "123456"), None),
    ("Sinocare iCan", ("826022F50005",), None),
    ("Sibionics GS1 / 2 / GS3", ("AB12CD34",), "Sibionics GS3"),
    ("AiDEX X / LinX", ("222227A2BC",), None),
    ("Yuwell Anytime", ("SN80001234",), None),
    ("Glutec MQ", ("MQ-0001",), None),
)

IDENTITY = """{"format":1,"curve":"P-256","identities":[{"label":"made up","privateKeyHex":"%s4444","certificateHex":"%s%s"}]}""" % (
    "0" * 60,
    "03000102030405060708090a0b0c0d0e0f1000005f92a79201000000000000000004a85b3aad6f3a346d85523141cb434e1caf4c642b2b3cc952cb07a635cb6a1df1"
    "bcbdadb66bae8eb25eca92f8b08b67be02cc736150dd7ffcd3f019c875f9ffde", "0" * 128)


def sensor_screens():
    home()
    scroll_top()
    shot_all("main screen", 3)
    open_sensor()
    shot_all("choice", 3)
    scroll_top()
    tap("Libre 2 / Libre 2 Plus")
    time.sleep(2)
    shot_all("scan", 2)
    # Away and back: the scan stops and starts again
    sh("input keyevent 3")
    time.sleep(3)
    launch()
    shot("scan after home")
    back()


def disconnect():
    tap(L("native_cgm_disconnect"), lowest=True)
    time.sleep(1)
    shot("disconnect question")
    tap("OK")
    time.sleep(2)


def open_choice():
    """The list of sensors, also when a step before has left one connected."""
    open_sensor()
    if match(tree(), L("native_cgm_disconnect")):
        disconnect()
    wait(L("native_cgm_new_sensor"), 10)


def connect_by_code(name, codes, kind):
    def work():
        tap_node(scroll_find(name))
        time.sleep(2)
        shot(f"{name} empty")
        for i, code in enumerate(codes):
            type_in(i, code)
        if kind:
            tap_node(scroll_find(kind))
        shot_all(f"{name} typed", 2)
        tap(L("native_cgm_connect"), lowest=True)
        time.sleep(4)
        shot_all(f"{name} connecting", 2)
        disconnect()
        if not wait(L("native_cgm_new_sensor"), 10):
            raise RuntimeError("the list of sensors did not come back")
    return work


def survives_restart():
    """A sensor and its page are there again after the app was ended."""
    tap_node(scroll_find("Medtrum Nano"))
    type_in(0, "1A2B3C4D")
    tap(L("native_cgm_connect"), lowest=True)
    time.sleep(3)
    sh(f"am force-stop {PKG}")
    launch()
    time.sleep(8)
    open_sensor()
    if not wait("Medtrum TouchCare Nano", 15):
        raise RuntimeError("the sensor was forgotten")
    shot("after a restart")
    disconnect()


def libre3_file():
    pathlib.Path("identity.json").write_text(IDENTITY)
    pathlib.Path("other.json").write_text("{}")
    # The file manager opens where it was last: in the folder of AAPS
    adb("push", "identity.json", "/sdcard/AAPS/identity.json")
    adb("push", "other.json", "/sdcard/AAPS/other.json")
    scroll_top()
    tap_node(scroll_find("Libre 3 / 3 Plus"))
    time.sleep(1)
    shot_all("Libre 3 scan without keys", 2)
    # An account ID typed by hand. No sign-in here: this must not ask the real server
    scroll_top()
    tap_node(scroll_find(L("native_cgm_account")))
    time.sleep(1)
    shot("Libre 3 account")
    tap(L("native_cgm_account_manual"))
    type_in(0, "123456789")
    hide_keyboard()
    shot("Libre 3 account ID typed")
    tap(L("native_cgm_account_save"), lowest=True)
    if not wait(L("native_cgm_account_has"), 5):
        raise RuntimeError("the account ID was not taken")
    shot("Libre 3 account ID saved")
    tap(L("native_cgm_to_scan"), lowest=True)
    scroll_top()
    tap_node(scroll_find(L("native_cgm_libre3")))
    time.sleep(1)
    shot_all("Libre 3 keys", 2)
    for name, answer in (("other.json", "native_cgm_identity_no"), ("identity.json", "native_cgm_keys_has")):
        scroll_top()
        tap_node(scroll_find(L("native_cgm_identity_choose")))
        time.sleep(3)
        shot(f"picker {name}")
        tap(name)
        if not wait(L(answer), 10):
            raise RuntimeError(f"wrong answer to {name}")
        shot(f"Libre 3 after {name}")
    tap(L("native_cgm_to_scan"), lowest=True)
    if not wait(L("native_cgm_hold"), 5):
        raise RuntimeError("the scan did not open after the right file")
    shot_all("Libre 3 scan with keys", 2)
    back()


def emulated_dexcom():
    """A made up Dexcom G7 that runs for three days already: its values go the whole way into AAPS."""
    scroll_top()
    tap_node(scroll_find("Dexcom G7 / ONE+"))
    time.sleep(1)
    shot("Dexcom code")
    type_in(0, "2001")
    tap(L("native_cgm_next"), lowest=True)
    hits = wait("DX022001", 60)
    shot("Dexcom found")
    if hits:
        tap_node(hits[0])
    end = time.time() + 8 * 60
    while time.time() < end:
        time.sleep(15)
        if match(tree(), L("native_cgm_just_now"), contains=True) and not match(tree(), L("native_cgm_connecting")):
            break
    shot_all("Dexcom sensor", 3)
    tap(L("native_cgm_readings"))
    time.sleep(2)
    shot("Dexcom readings")
    back()
    scroll_top()
    tap_node(scroll_find(L("native_cgm_errors")))
    time.sleep(1)
    shot_all("Dexcom errors", 2)
    home()
    scroll_top()
    shot_all("main screen with values", 3)
    # A second value has to come by itself, with the screen off
    background(6 * 60)
    home()
    scroll_top()
    shot("main screen after the background")


def background(seconds=60):
    """The app stays alive with the screen off."""
    before = sh(f"pidof {PKG}").strip()
    sh("input keyevent 26")
    time.sleep(seconds)
    sh("input keyevent 26")
    sh("input keyevent 82")
    time.sleep(3)
    log("process before and after the screen was off:", before, sh(f"pidof {PKG}").strip())


def main():
    setup()
    set_system(lang="uk", dark=False)
    time.sleep(20)
    step("sensor screens", sensor_screens)
    for name, codes, kind in CODES:
        step(name, lambda: (open_choice(), connect_by_code(name, codes, kind)()))
    step("restart", lambda: (open_choice(), survives_restart()))
    step("Libre 3 file", lambda: (open_choice(), libre3_file()))
    step("emulated Dexcom", lambda: (open_choice(), emulated_dexcom()))


try:
    main()
except Exception as e:
    log("!! WALK FAILED:", repr(e))
    log(traceback.format_exc())
    tree()
    shot("FAILED walk")
finally:
    crash = adb("logcat", "-d", "-b", "crash", timeout=60)
    (OUT / "crash.txt").write_text(crash)
    lines = adb("logcat", "-d", timeout=60).splitlines()
    (OUT / "logcat-tail.txt").write_text("\n".join(l for l in lines if "AndroidRuntime" in l or "BGSOURCE" in l or "native" in l.lower())[-300_000:])
    log("crash buffer lines:", len(crash.splitlines()), "pictures:", counter)
