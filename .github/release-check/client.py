"""Runs the full app and AAPSClient on one emulator with a real Nightscout between them, pairs them, and walks the client.

The helpers come from .github/mock-devices/walk.py: everything above its last block is run here.
Usage: client.py <test APK of the full app> <AAPSClient APK> <out dir> <section>-<look>. For the review only, drop it before a merge.
"""
import json
import math
import pathlib
import sys
import threading
import time
import traceback
import urllib.request

FULL_APK, CLIENT_APK, OUT_DIR, VARIANT = sys.argv[1:5]
FULL, CLIENT = "info.nightscout.androidaps.test", "info.nightscout.aapsclient"
sys.argv = ["walk.py", FULL_APK, OUT_DIR, VARIANT]
source = pathlib.Path(".github/mock-devices/walk.py").read_text()
exec(compile(source[:source.rindex("\ntry:\n    main()")], "walk.py", "exec"), globals())
_node_init = Node.__init__


def _clean_node(self, e):
    """A setting that syncs with the main phone has a small picture after its name, in the text a strange character."""
    _node_init(self, e)
    self.text = re.sub(r"[\s\ufffc\ufffd\ue000-\uf8ff]+$", "", self.text)


Node.__init__ = _clean_node
TOKEN = pathlib.Path("ns-token.txt").read_text().strip()


def use(pkg):
    """The helpers work with this app from now on."""
    globals()["PKG"] = pkg


def reverse():
    log("reverse:", adb("reverse", "tcp:1337", "tcp:1337").strip())


def preset(pkg, apk):
    """Installs the app and gives it the address of Nightscout before its first start, as settings of an older version."""
    log(pkg, adb("install", "-r", "-g", apk, timeout=300).strip())
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    reverse()
    xml = f"""<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="nsclientinternal_url">http://localhost:1337</string>
    <string name="nsclient_token">{TOKEN}</string>
    <boolean name="ConfigBuilder_Enabled_SYNC_NSClientV3Plugin" value="true" />
</map>
"""
    pathlib.Path("prefs.xml").write_text(xml)
    adb("push", "prefs.xml", "/data/local/tmp/prefs.xml")
    d = f"/data/data/{pkg}"
    log(sh(f"mkdir -p {d}/shared_prefs && cp /data/local/tmp/prefs.xml {d}/shared_prefs/{pkg}_preferences.xml && "
           f"chown -R $(stat -c %u:%g {d}) {d}/shared_prefs && chmod 660 {d}/shared_prefs/*.xml && restorecon -R {d}/shared_prefs && ls -lZ {d}/shared_prefs"))


def post_glucose(start, end):
    """The full app never sends made up readings to Nightscout, so the client gets a curve from here."""
    entries = [{"type": "sgv", "sgv": int(130 + 55 * math.sin(t / 5400)), "date": int(t * 1000), "device": "curve", "direction": "Flat",
                "dateString": time.strftime("%Y-%m-%dT%H:%M:%S.000Z", time.gmtime(t))} for t in range(int(start) // 300 * 300, int(end), 300)]
    request = urllib.request.Request(f"http://localhost:1337/api/v1/entries.json?token={TOKEN}", json.dumps(entries).encode(), {"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=30) as r:
        return r.status, len(entries)


def glucose_every_5_minutes():
    while True:
        time.sleep(300 - time.time() % 300 + 2)
        try:
            post_glucose(time.time() - 600, time.time())
        except Exception as e:
            log("no glucose sent:", repr(e))


def client_setup():
    use(CLIENT)
    preset(CLIENT, CLIENT_APK)
    sh(f"dumpsys deviceidle whitelist +{CLIENT}")
    launch()
    for _ in range(30):
        nodes = tree()
        if match(nodes, "Close sheet"):
            back()
        if match(nodes, "Next"):
            break
        time.sleep(1)
    shot("client майстер початок")
    done = set()
    for _ in range(40):
        nodes = tree()
        page = next((n.text for n in nodes if n.text and n.pkg == PKG), "")
        if match(nodes, "Close sheet"):
            back()
            continue
        if page not in done:
            done.add(page)
            shot(f"client майстер {page}")
        agree = match(nodes, "I understand and agree")
        if page.startswith("End User") and not agree:
            tap_node(scroll_find("I understand and agree"))
        elif agree:
            tap_node(agree[0])
        elif match(nodes, "Master password") and match(nodes, "Set"):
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
        elif match(nodes, "FINISH"):
            tap("FINISH")
            break
        nodes = tree()
        if match(nodes, "Next"):
            tap("Next")
        elif match(nodes, "FINISH"):
            tap("FINISH")
            break
        time.sleep(1.2)
    time.sleep(6)
    log("client setup finished, main screen:", home())
    shot("client головний екран після майстра")


def switch_app(pkg):
    use(pkg)
    sh(f"am start -n {pkg}/app.aaps.ComposeMainActivity")
    time.sleep(3)


def pair():
    """The PIN of the full app typed into the client."""
    switch_app(FULL)
    home()
    open_manage_item("authorized_clients_manage_label")
    settle()
    shot("пара авторизовані клієнти")
    tap("Add client")
    settle()
    for _ in range(3):
        if fields():
            break
        time.sleep(1)
    type_in(0, "Client")
    hide_keyboard()
    tap("PIN")
    shot("пара спосіб")
    for role in ("Admin", "Caregiver"):
        hits = match(tree(), role)
        if hits:
            tap_node(hits[0])
            break
    if match(tree(), "OK"):
        tap("OK")
    else:
        confirm()
    pin = None
    for _ in range(20):
        found = [re.sub(r"\D", "", n.text) for n in tree()]
        pin = next((p for p in found if len(p) == 8), None)
        if pin:
            break
        time.sleep(1)
    log("the PIN is shown:", bool(pin))
    switch_app(CLIENT)
    home()
    open_manage_item("pair_with_master_manage_label")
    settle()
    shot("пара client введення PIN")
    type_in(0, pin)
    tap(L("pair_with_master_pin_entry_submit"), lowest=True)
    for _ in range(3):
        time.sleep(4)
        settle()
        shot("пара client після PIN")
        hits = match(tree(), L("pair_with_master_confirm_pair"))
        if not hits:
            break
        tap_node(max(hits, key=lambda n: n.center[1]))
    time.sleep(10)
    shot("пара client готово")
    home()
    switch_app(FULL)
    settle()
    shot("пара повна версія готово")


def close_loop_of_the_full_app():
    """So that the client has results of the loop to show."""
    switch_app(FULL)
    home()
    scroll_top()
    pill = min((n for n in tree() if n.pkg == PKG and n.clickable and n.label() and n.center[1] < size()[1] * 0.2), key=lambda n: n.center[0] + n.center[1])
    log("the pill of the loop:", pill.label())
    tap_node(pill)
    settle()
    shot("повна вікно петлі")
    tap(L("sheet_loop_short_closed"))
    settle()
    shot("повна петля питання")
    confirm()
    time.sleep(5)
    home()


def control():
    """Commands from the client reach the full app."""
    def bolus():
        switch_app(CLIENT)
        home()
        tap(L("add"), lowest=True)
        settle()
        tap(L("bolus_card"))
        settle()
        shot("client болюс вікно")
        tap("+1", contains=True)
        settle()
        shot("client болюс обрано 1")
        confirm()
        time.sleep(4)
        settle()
        shot("client болюс підтвердження")
        confirm()
        time.sleep(3)
        shot("client болюс подається")
        time.sleep(60)
        shot("client після болюсу")
        log("client after the bolus:", main_texts())
        switch_app(FULL)
        log("повна after the bolus of the client:", main_texts())
        shot("повна після болюсу від client")

    def temp_target():
        switch_app(CLIENT)
        tile(L("target") if STR[LANG].get("target") else "Target")
        shot_all("керування client ціль", 3)

    def menus():
        switch_app(CLIENT)
        for key in ("add", "manage"):
            home()
            tap(L(key), lowest=True)
            settle()
            shot_all(f"керування client {key}", 3)

    def both():
        for pkg, name in ((FULL, "повна"), (CLIENT, "client")):
            switch_app(pkg)
            home()
            scroll_top()
            log(name, "main screen:", main_texts())
            shot_all(f"керування {name} головний", 5)

    step("both main screens", both)
    step("menus", menus)
    step("target", temp_target)
    step("bolus from the client", bolus)
    step("closed loop state after some minutes", lambda: (time.sleep(240), both()))


def client_main():
    log("glucose sent:", post_glucose(time.time() - 24 * 3600, time.time()))
    threading.Thread(target=glucose_every_5_minutes, daemon=True).start()
    use(FULL)
    preset(FULL, FULL_APK)
    setup()
    client_setup()
    step("pairing", pair)
    step("closed loop", close_loop_of_the_full_app)
    dark, font, density = {"light": (False, 1.0, None), "small": (True, 1.3, 540), "dark": (True, 1.0, None)}[LOOK]
    switch_app(FULL)
    set_system(lang="uk", dark=dark, font=font, density=density)
    adb("root")
    time.sleep(3)
    reverse()
    time.sleep(20)
    switch_app(CLIENT)
    home()
    log("client main screen:", main_texts())
    if LOOK == "light":
        step("all options, light theme", all_options_and_light)
    {
        "menu": lambda: explore("client меню", scroll_top, pages=1, only=lambda n: n.center[1] > bar_top()),
        "manage": lambda: explore("client керування", lambda: tap(L("manage"), lowest=True), pages=3),
        "treatments": lambda: explore("client лікування", lambda: tap(L("add"), lowest=True), pages=2),
        "tiles": lambda: explore("client плитка", scroll_top, pages=1, only=lambda n: n.center[1] <= bar_top()),
        "settings": lambda: explore("client налаштування", lambda: open_manage_item("settings"), pages=5, deep_pages=3),
        "config": lambda: explore("client конфігурація", lambda: open_manage_item("nav_configuration"), pages=2),
        "control": control,
        "sizes": sizes,
    }[SECTION]()


try:
    client_main()
except Exception as e:
    log("!! WALK FAILED:", repr(e))
    log(traceback.format_exc())
    tree()
    shot("FAILED walk")
finally:
    crash = adb("logcat", "-d", "-b", "crash", timeout=60)
    (OUT / "crash.txt").write_text(crash)
    lines = adb("logcat", "-d", timeout=60).splitlines()
    keep = [l for l in lines if (" E " in l or "NSCLIENT" in l) and TOKEN not in l]
    (OUT / "logcat-tail.txt").write_text("\n".join(keep[-3000:]))
    log("crash buffer lines:", len(crash.splitlines()), "pictures:", counter)
