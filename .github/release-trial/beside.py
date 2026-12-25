"""Checks that the separate test apps (-PaapsTrial) live next to the working ones on one phone.

Usage: beside.py <old test app> <working app> <working client> <new test app> <new test client> <out dir>
The working app is set up first, then stopped by force. The new apps are installed and used, and the data of the working app
has to stay the same, byte for byte. The helpers come from .github/mock-devices/walk.py. For the review only, drop it before a merge.
"""
import pathlib
import sys

OLD_APK, WORK_APK, WORK_CLIENT_APK, TRIAL_APK, TRIAL_CLIENT_APK, OUT_DIR = sys.argv[1:7]
OLD, WORK, WORK_CLIENT = "info.nightscout.androidaps.test", "info.nightscout.androidaps", "info.nightscout.aapsclient"
TRIAL, TRIAL_CLIENT = WORK + ".trial", WORK_CLIENT + ".trial"
sys.argv = ["walk.py", WORK_APK, OUT_DIR, "config-light"]
source = pathlib.Path(".github/mock-devices/walk.py").read_text()
exec(compile(source[:source.rindex("\ntry:\n    main()")], "walk.py", "exec"), globals())
STR["en"]["test_sensor"], STR["en"]["test_pump"] = STR["en"]["random_bg"], STR["en"]["virtual_pump"]
MAIN = "app.aaps.ComposeMainActivity"
bad = []


def check(name, ok, detail=""):
    log("CHECK", "ok  " if ok else "FAIL", name, detail)
    if not ok:
        bad.append(name)


def install(apk):
    return adb("install", "-g", apk, timeout=300).strip().splitlines()[-1]


def runs(pkg):
    return bool(sh(f"pidof {pkg}").strip())


def stopped(pkg):
    return "stopped=true" in sh(f"dumpsys package {pkg} | grep -m1 'User 0:'")


def data_of(pkg):
    """The check sums of all settings and database files of an app."""
    return sh(f"cd /data/data/{pkg} && find shared_prefs databases files -type f | sort | xargs sha256sum", timeout=60)


def start(pkg):
    sh(f"am start -n {pkg}/{MAIN}")
    time.sleep(12)


def setup_as(pkg, apk):
    globals()["PKG"], globals()["APK"] = pkg, apk
    setup()


def main():
    log("old test app:", install(OLD_APK))
    check("working app installs", install(WORK_APK) == "Success")
    check("working client installs", install(WORK_CLIENT_APK) == "Success")
    setup_as(WORK, WORK_APK)
    home()
    shot("working app is set up")
    start(WORK_CLIENT)
    check("working client runs", runs(WORK_CLIENT))
    adb("root")
    time.sleep(3)
    adb("wait-for-device")
    for p in (WORK, WORK_CLIENT):
        sh(f"am force-stop {p}")
    time.sleep(3)
    before = {p: data_of(p) for p in (WORK, WORK_CLIENT)}
    log("files with settings and data:", {p: len(v.splitlines()) for p, v in before.items()})
    check("there is data to compare", all("shared_prefs" in v and "databases" in v for v in before.values()))

    for name, apk in (("test app", TRIAL_APK), ("test client", TRIAL_CLIENT_APK)):
        result = install(apk)
        check(f"{name} installs next to the others", result == "Success", result)
    packages = sh("pm list packages info.nightscout").split()
    log(packages)
    check("all five apps are there", all(f"package:{p}" in packages for p in (OLD, WORK, WORK_CLIENT, TRIAL, TRIAL_CLIENT)))
    setup_as(TRIAL, TRIAL_APK)
    home()
    shot("test app is set up")
    start(TRIAL_CLIENT)
    shot("test client started")
    check("test client runs", runs(TRIAL_CLIENT))
    start(TRIAL)
    time.sleep(150)
    check("test app runs", runs(TRIAL))
    for p in (WORK, WORK_CLIENT):
        check(f"{p} is still stopped", stopped(p) and not runs(p))
        check(f"{p}: settings and data are the same", data_of(p) == before[p])

    # What can wake an app that was stopped by force: a message with the flag for stopped apps, as xDrip+ sends it
    now = int(time.time() * 1000)
    # xDrip+ names each app that listens, a message to nobody by name does not reach an app at all
    bg = (f"-p {WORK} -a com.eveningoutpost.dexdrip.BgEstimate --ed com.eveningoutpost.dexdrip.Extras.BgEstimate 120 "
          f"--el com.eveningoutpost.dexdrip.Extras.Time {now}")
    sh(f"am broadcast -f 0x01000000 {bg}")
    time.sleep(6)
    log("INFO a plain glucose message wakes the working app:", runs(WORK))
    sh(f"am broadcast -f 0x01000020 {bg}")
    time.sleep(6)
    log("INFO a glucose message for stopped apps too wakes the working app:", runs(WORK))
    log("receivers of the watch data of AAPSClient:", sh("cmd package query-receivers --brief -a app.aaps.aapsclient.weardata"))
    log(sh("dumpsys package permission app.aaps.weardata.permission | head -12"))

    # Both at the same time
    for p, label in ((WORK, "working app after the test app"), (WORK_CLIENT, "working client after"), (TRIAL_CLIENT, "test client after"), (TRIAL, "test app after")):
        globals()["PKG"] = p
        start(p)
        shot(label)
    for p in (WORK, WORK_CLIENT, TRIAL, TRIAL_CLIENT):
        check(f"{p} runs, all at the same time", runs(p))
        log(p, sh(f"dumpsys package {p} | grep -m1 versionName").strip())
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    w, h = size()
    sh(f"input swipe {w // 2} {int(h * .85)} {w // 2} {int(h * .2)} 300")
    time.sleep(3)
    shot("names and icons")

    # The working app does not need the test app
    for p in (TRIAL, TRIAL_CLIENT):
        log(adb("uninstall", p, timeout=60).strip())
    check("working apps stay after the test apps are removed", all(f"package:{p}" in sh("pm list packages info.nightscout").split() for p in (WORK, WORK_CLIENT)))
    globals()["PKG"] = WORK
    start(WORK)
    home()
    shot("working app after the test apps were removed")


try:
    main()
except Exception as e:
    bad.append("the script stopped")
    log("!! BESIDE CHECK FAILED:", repr(e))
    log(traceback.format_exc())
    tree()
    shot("FAILED beside")
finally:
    crash = adb("logcat", "-d", "-b", "crash", timeout=60)
    (OUT / "crash.txt").write_text(crash)
    log("crash buffer lines:", len(crash.splitlines()), "pictures:", counter)
    log("RESULT", "all checks ok" if not bad else f"failed: {bad}")
sys.exit(1 if bad else 0)
