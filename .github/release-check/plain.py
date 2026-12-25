"""Sets up the plain full app, the one that is released, and checks that it offers no test sensor and no test pump.

Usage: plain.py <APK of the full app> <out dir>. For the review only, drop it before a merge.
"""
import pathlib
import sys

APK_, OUT_ = sys.argv[1:3]
sys.argv = ["walk.py", APK_, OUT_, "config-light"]
source = pathlib.Path(".github/mock-devices/walk.py").read_text()
exec(compile(source[:source.rindex("\ntry:\n    main()")], "walk.py", "exec"), globals())
PKG = "info.nightscout.androidaps"
TEST_NAMES = {STR[lang][key] for lang in STR for key in ("test_sensor", "test_pump") if key in STR[lang]}
# The wizard of the helpers picks the test devices. Here it picks the simulated ones of AAPS.
STR["en"]["test_sensor"], STR["en"]["test_pump"] = STR["en"]["random_bg"], STR["en"]["virtual_pump"]


def names_in(category):
    """All names of the plugins of a category."""
    home()
    open_category(category)
    found = set()
    for _ in range(12):
        nodes = tree()
        now = {n.text for n in nodes if n.text and n.pkg == PKG}
        if now <= found:
            break
        found |= now
        swipe_up()
    shot(f"plain {category}")
    return found


try:
    setup()
    for category in ("configbuilder_bgsource", "configbuilder_pump"):
        names = names_in(category)
        log(category, sorted(names))
        log("RESULT", category, "test devices offered:", sorted(names & TEST_NAMES) or "none")
    home()
    shot_all("plain main screen", 4)
except Exception as e:
    log("!! PLAIN CHECK FAILED:", repr(e))
    log(traceback.format_exc())
    tree()
    shot("FAILED plain")
finally:
    crash = adb("logcat", "-d", "-b", "crash", timeout=60)
    (OUT / "crash.txt").write_text(crash)
    log("crash buffer lines:", len(crash.splitlines()), "pictures:", counter)
