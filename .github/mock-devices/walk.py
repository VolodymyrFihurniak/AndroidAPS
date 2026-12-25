"""Walks through the screens of the test APK on an emulator and saves a picture and the UI tree of each.

The setup follows app/src/androidTest/.../SetupWizardE2ETest.kt, but it drives the real APK from outside, with the test
sensor and the test pump. Usage: walk.py <apk> <out dir> <section>-<light|small>. For the review only, drop it before a merge.
"""
import pathlib
import re
import subprocess
import sys
import time
import traceback
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
SECTION, LOOK = sys.argv[3].rsplit("-", 1)
PKG = "info.nightscout.androidaps.test"
OUT.mkdir(parents=True, exist_ok=True)
START = time.time()
BUDGET = 45 * 60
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
        self.selected = e.get("selected") == "true"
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
    """The main screen is the bottom bar with the first button chosen: the bar stays on the pages behind it."""
    s = STR[lang] if lang else STR[LANG]
    tabs = [n for n in nodes if n.selected and n.pkg == PKG and s["nav_home"].casefold() in n.label().casefold()]
    return bool(tabs) and bool(match(nodes, s["manage"]))


def confirm():
    """Presses the button of a question. It says what it does now, so it is found by its place: the lowest, on the right."""
    settle(4)
    nodes = [n for n in tree() if n.pkg == PKG and n.clickable and n.enabled and n.label()]
    if not nodes:
        return False
    low = max(n.center[1] for n in nodes)
    n = max((n for n in nodes if low - n.center[1] < 40), key=lambda n: n.center[0])
    log("confirm:", n.label())
    tap_node(n)
    return True


def home():
    """Back to the main screen."""
    for _ in range(8):
        nodes = tree()
        if on_main(nodes) or on_main(nodes, "en"):
            if not match(nodes, "Close sheet") and not match(nodes, "Закрити аркуш"):
                return True
            back()
            continue
        tabs = match(nodes, L("nav_home"))
        if tabs and match(nodes, L("manage")) and tabs[-1].center[1] > size()[1] * 0.8:
            tap_node(tabs[-1])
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
    shot_all("wizard welcome", 2)
    next_to("End User License Agreement")
    tap_node(scroll_find("I understand and agree"))
    next_to("Permissions")
    shot("wizard permissions")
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
    next_to("Who is using this phone?")
    next_to("BG Source")
    pick(STR["en"]["test_sensor"])
    shot("wizard test sensor picked")
    next_to("Communication")
    next_to("Client control")
    next_to("Patient type")
    tap("Adult")
    next_to("Insulin")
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
    wait("Confirm")
    confirm()
    time.sleep(3)
    for _ in range(4):
        if wait("Next", 3):
            break
        back()
    next_to("Pump")
    pick(STR["en"]["test_pump"])
    shot("wizard test pump picked")
    next_to("APS")
    next_to("Sensitivity detection")
    for _ in range(4):
        nodes = tree()
        if match(nodes, "Finish"):
            break
        tap("Next")
        time.sleep(1)
    tap("Finish")
    time.sleep(6)
    log("setup finished, main screen:", home())


# ---- walk ----
SKIP = re.compile(r"(^search|^пошук|^clear|documentation|glucose graph|графік глюкози|whole range|увесь діапазон|вийти|вихід|exit|майстер налаштуван|setup wizard|скинути|reset|видалити|delete|clear)", re.I)


def sign(label):
    """A label without its numbers: "4m ago" and "5m ago" are the same item."""
    return re.sub(r"[-+]?[0-9][0-9.,:]*", "#", label)


def items_on(nodes, top=0, bottom=10 ** 6):
    return [n for n in nodes if n.pkg == PKG and n.clickable and n.enabled and n.label() and top <= n.center[1] <= bottom]


def explore(name, open_surface, pages=4, deep_pages=5, skip=SKIP, only=None):
    """Opens a menu, takes its picture, then opens each of its items in turn."""
    if time.time() - START > BUDGET:
        log("out of time before", name)
        return
    log("== explore", name)
    try:
        home()
        open_surface()
        base = texts(tree())
        shot_all(name, pages)
        home()
        done = set()
        for page in range(pages):
            while True:
                if time.time() - START > BUDGET:
                    log("out of time in", name)
                    return
                home()
                open_surface()
                for _ in range(page):
                    swipe_up()
                nodes = tree()
                todo = [n for n in items_on(nodes) if sign(n.label()) not in done and (only is None or only(n))]
                if not todo:
                    break
                n = todo[0]
                label = n.label()
                done.add(sign(label))
                if skip and skip.search(label):
                    log("skip", label)
                    continue
                before = texts(nodes)
                tap_node(n)
                time.sleep(1.2)
                alive()
                now = tree()
                if now and not any(x.pkg == PKG for x in now):
                    shot(f"{name} {label} OTHER APP")
                    back()
                    continue
                if texts(now) == before:
                    log("no change:", label)
                    continue
                shot_all(f"{name} {label}", deep_pages)
            if page > 0 and not nodes:
                break
    except Exception as e:  # one broken menu must not end the walk
        log("!! explore", name, "failed:", repr(e))
        log(traceback.format_exc())
        shot(f"FAILED {name}")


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
            if on_main(nodes, lang) or match(nodes, "Закрити аркуш") or (lang == "uk" and match(nodes, PERMISSIONS[0])):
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


def bar_top():
    """Where the bottom bar begins."""
    return size()[1] * 0.86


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


def switch_to(name):
    tap_node(scroll_find(name))
    for _ in range(3):  # the swap question, and the "real pump" question the first time
        time.sleep(1)
        ok = match(tree(), L("ok")) or match(tree(), "OK")
        if not ok:
            break
        shot(f"захист питання {name}")
        tap_node(ok[0])
    time.sleep(3)


def guard_check():
    """A real pump picked while the test sensor is on: the sensor must go off and the loop must stay off."""
    log("== guard check")
    try:
        home()
        open_category("configbuilder_pump")
        shot_all("захист список помп", 3)
        scroll_top()
        switch_to("Dana-i/RS")
        shot("захист вибрано справжню помпу")
        home()
        open_category("configbuilder_bgsource")
        nodes = tree()
        log("guard: test sensor still listed with a real pump:", bool(match(nodes, L("test_sensor"))))
        shot_all("захист джерела ГК зі справжньою помпою", 3)
        home()
        time.sleep(75)
        scroll_top()
        log("guard: main screen with a real pump:", [n.text or n.desc for n in tree() if n.text or n.desc])
        shot_all("захист головний екран зі справжньою помпою", 3)
        home()
        open_category("configbuilder_pump")
        switch_to(L("test_pump"))
        home()
        open_category("configbuilder_bgsource")
        switch_to(L("test_sensor"))
        shot("захист повернули тестові пристрої")
        home()
    except Exception as e:
        log("!! guard check failed:", repr(e))
        log(traceback.format_exc())
        shot("FAILED захист")


def tap_any(*labels, timeout=15, contains=False):
    end = time.time() + timeout
    while time.time() < end:
        nodes = tree()
        for label in labels:
            hits = match(nodes, label, contains)
            if hits:
                tap_node(hits[0])
                return label
        time.sleep(0.5)
    raise RuntimeError(f"none of {labels}: {[n.text or n.desc for n in tree() if n.text or n.desc][:40]}")


def tile(title):
    """A tile of the main screen. The loop is a button on the board now ("Петля вимкнена"), the pump a part of the row under the tiles."""
    home()
    scroll_top()
    tap_node(scroll_find(title, contains=title in (L("loop"), L("pump"))))
    settle()


def main_texts():
    home()
    scroll_top()
    return [n.text or n.desc for n in tree() if n.text or n.desc][:60]


def step(name, block):
    try:
        log("==", name)
        block()
    except Exception as e:
        log("!!", name, "failed:", repr(e))
        log(traceback.format_exc())
        shot(f"FAILED {name}")


def by_english(text):
    """The label in the language of the app of a text known in English."""
    for key, value in STR["en"].items():
        if value == text and STR[LANG].get(key):
            return STR[LANG][key]
    return text


def ok_if_asked():
    settle(4)
    hits = match(tree(), "OK") or match(tree(), L("confirm"))
    if hits:
        tap_node(hits[0])
        time.sleep(1)


def all_options_and_light():
    """Simple mode off, so that every menu is there, and the light theme, which simple mode does not offer."""
    home()
    open_manage_item("settings")
    settle()
    tap_node(scroll_find(by_english("General")))
    settle()
    tap_node(scroll_find(L("pref_title_simple_mode")))
    ok_if_asked()
    shot("простий режим вимкнено")
    home()
    open_manage_item("settings")
    settle()
    tap_node(scroll_find(L("appearance")))
    settle()
    tap_node(scroll_find(L("pref_title_app_color_scheme")))
    settle()
    tap(L("pref_light_theme"))
    ok_if_asked()
    home()
    shot("світла тема")


def loop_check():
    """The loop closed on the test devices, a bolus, a temp target, and each scenario of the test sensor."""
    def close_loop():
        tile(L("loop") if STR[LANG].get("loop") else "Loop")
        tap(L("sheet_loop_short_closed"))
        settle()
        shot("петля закрити питання")
        confirm()
        time.sleep(20)
        shot("петля після закриття")
        log("closed loop:", main_texts())

    def bolus():
        home()
        tap(L("add"), lowest=True)
        settle()
        tap(L("bolus_card"))
        settle()
        shot("болюс вікно")
        tap("+1", contains=True)
        settle()
        shot("болюс обрано 1")
        confirm()
        settle()
        shot("болюс підтвердження")
        confirm()
        time.sleep(12)
        shot("болюс подається")
        time.sleep(15)
        log("after the bolus:", main_texts())
        shot("після болюсу")

    def scenario(key):
        home()
        open_manage_item("settings")
        settle()
        tap_node(scroll_find(L("test_sensor")))
        settle()
        tap_node(scroll_find(L("test_sensor_scenario")))
        settle()
        shot("тестовий сенсор вибір")
        tap(L(key))
        time.sleep(1)
        hits = match(tree(), "OK")
        if hits:
            tap_node(hits[0])
        time.sleep(2)
        shot(f"тестовий сенсор обрано {key}")

    step("closed loop", close_loop)
    step("bolus", bolus)
    step("scenario high", lambda: scenario("test_sensor_high"))
    time.sleep(6 * 60)
    log("high:", main_texts())
    shot_all("петля високий цукор", 4)
    for title in ("loop", "bolus_card", "iob", "pump"):
        step(f"sheet {title}", lambda: (tile(L(title)), shot_all(f"петля вікно {title}", 4)))
    step("scenario low", lambda: scenario("test_sensor_low"))
    time.sleep(6 * 60)
    log("low:", main_texts())
    shot_all("петля низький цукор", 3)
    step("scenario lost", lambda: scenario("test_sensor_lost"))
    time.sleep(12 * 60)
    log("lost:", main_texts())
    shot_all("петля сигнал втрачено", 3)


def sizes():
    for font, label in ((1.0, "звичайний"), (1.3, "шрифт 130"), (2.0, "шрифт 200")):
        set_system(font=font)
        scroll_top()
        shot_all(f"головний екран {label}", 8)
    set_system(font=1.0)
    sh("settings put system accelerometer_rotation 0")
    sh("settings put system user_rotation 1")
    time.sleep(5)
    close_permissions(tree())
    time.sleep(1)
    shot_all("головний екран альбомна", 5)
    sh("settings put system user_rotation 0")


def main():
    setup()
    dark, font, density = {"light": (False, 1.0, None), "small": (True, 1.3, 540)}[LOOK]
    set_system(lang="uk", dark=dark, font=font, density=density)
    if LOOK == "light" and SECTION != "loop":
        step("all options, light theme", all_options_and_light)
    # The first readings and the first loop run
    time.sleep(20)
    scroll_top()
    log("main screen texts:", [n.text or n.desc for n in tree() if n.text or n.desc])
    {
        "menu": lambda: explore("меню", scroll_top, pages=1, only=lambda n: n.center[1] > bar_top()),
        "manage": lambda: explore("керування", lambda: tap(L("manage"), lowest=True), pages=3),
        "treatments": lambda: explore("лікування", lambda: tap(L("add"), lowest=True), pages=2),
        "tiles": lambda: explore("плитка", scroll_top, pages=4 if LOOK == "small" else 2, only=lambda n: n.center[1] <= bar_top()),
        "settings": lambda: explore("налаштування", lambda: open_manage_item("settings"), pages=5, deep_pages=3),
        "config": lambda: explore("конфігурація", lambda: open_manage_item("nav_configuration"), pages=2),
        "guard": guard_check,
        "loop": loop_check,
        "sizes": sizes,
    }[SECTION]()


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
    (OUT / "logcat-tail.txt").write_text("\n".join(l for l in lines if " E " in l or "BGSOURCE" in l or "CONSTRAINTS" in l)[-300_000:])
    log("crash buffer lines:", len(crash.splitlines()), "pictures:", counter)
