"""Builds and verifies dist/CarrierStatusBar-v<version>.zip. Needs JDK 17+ and the Android SDK.

Usage: python build.py [path/to/SystemUI.apk ...]
With SystemUI.apk files, also checks that every class, method and field the hook uses exists in them.
"""
import os
import re
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
BUILD, DIST = ROOT / "build", ROOT / "dist"
SDK = Path(os.environ.get("ANDROID_HOME") or Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")
APK_NAME = "CarrierStatusBar.apk"
KEYSTORE = ROOT / "signing/carrier.keystore"
KEYPASS = "carrier-local"  # local self-signed key, only needed so updates install over each other


def newest(folder):
    return max(folder.iterdir(), key=lambda p: [int(n) for n in re.findall(r"\d+", p.name)])


TOOLS, ANDROID_JAR = newest(SDK / "build-tools"), newest(SDK / "platforms") / "android.jar"


def run(*cmd):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True,
                       encoding="utf-8", errors="replace")
    if r.returncode:
        sys.exit(f"FAILED: {cmd[0]}\n{r.stdout}\n{r.stderr}")
    return r.stdout


def java_files(folder):
    return sorted(folder.rglob("*.java"))


def check(ok, what):
    if not ok:
        sys.exit(f"CHECK FAILED: {what}")
    print(f"  ok  {what}")


def build_apk():
    shutil.rmtree(BUILD, ignore_errors=True)
    for d in ("stubs", "classes", "dex"):
        (BUILD / d).mkdir(parents=True)
    run("javac", "--release", "17", "-d", BUILD / "stubs", *java_files(ROOT / "xposed-stubs"))
    run("javac", "--release", "17", "-Xlint:all,-options,-classfile", "-Werror",
        "-cp", f"{ANDROID_JAR}{os.pathsep}{BUILD / 'stubs'}",
        "-d", BUILD / "classes", *java_files(ROOT / "app/src"))
    run(TOOLS / "d8.bat", "--release", "--min-api", "35", "--lib", ANDROID_JAR,
        "--classpath", BUILD / "stubs", "--output", BUILD / "dex",
        *sorted((BUILD / "classes").rglob("*.class")))

    run(TOOLS / "aapt2.exe", "compile", "--dir", ROOT / "app/res", "-o", BUILD / "res.zip")
    raw = BUILD / "raw.apk"
    run(TOOLS / "aapt2.exe", "link", "-I", ANDROID_JAR, "--manifest",
        ROOT / "app/AndroidManifest.xml", "-A", ROOT / "app/assets", "-o", raw, BUILD / "res.zip")
    with zipfile.ZipFile(raw, "a", zipfile.ZIP_DEFLATED) as z:
        z.write(BUILD / "dex/classes.dex", "classes.dex")

    apk = BUILD / APK_NAME
    run(TOOLS / "zipalign.exe", "-f", "4", raw, apk)
    if not KEYSTORE.exists():
        KEYSTORE.parent.mkdir(exist_ok=True)
        run("keytool", "-genkeypair", "-keystore", KEYSTORE, "-storepass", KEYPASS,
            "-alias", "carrier", "-keyalg", "RSA", "-keysize", "2048", "-validity", "10000",
            "-dname", "CN=CarrierStatusBar")
    run(TOOLS / "apksigner.bat", "sign", "--ks", KEYSTORE, "--ks-pass", f"pass:{KEYPASS}", apk)
    return apk


def build_zip(apk):
    module = ROOT / "module"
    props = dict(l.split("=", 1) for l in
                 (module / "module.prop").read_text("utf-8").splitlines() if "=" in l)
    DIST.mkdir(exist_ok=True)
    out = DIST / f"CarrierStatusBar-v{props['version']}.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for f in sorted(p for p in module.rglob("*") if p.is_file()):
            z.writestr(f.relative_to(module).as_posix(),
                       f.read_bytes().replace(b"\r\n", b"\n"))  # sh needs LF
        z.write(apk, APK_NAME)
    return out, props


def verify(apk, out, props):
    print("Verifying")
    run(TOOLS / "apksigner.bat", "verify", "--min-sdk-version", "35", apk)
    check(True, "APK signature")
    manifest = run(TOOLS / "aapt2.exe", "dump", "xmltree", "--file", "AndroidManifest.xml", apk)
    check(all(k in manifest for k in
              ("xposedmodule", "xposeddescription", "xposedminversion", "xposedscope")),
          "LSPosed metadata")
    check(f'versionName(0x0101021c)="{props["version"]}"' in manifest,
          "APK and module versions match")
    dex = run(TOOLS / "dexdump.exe", BUILD / "dex/classes.dex")
    classes = re.findall(r"Class descriptor\s+: 'L(.*?);'", dex)
    entry = zipfile.ZipFile(apk).read("assets/xposed_init").decode().strip()
    check(entry.replace(".", "/") in classes, f"entry class {entry} is in the dex")
    check(not any(c.startswith("de/robv") for c in classes), "Xposed stubs are not bundled")
    z = zipfile.ZipFile(out)
    check(z.testzip() is None and set(z.namelist()) == {
        "module.prop", "customize.sh", "service.sh", "uninstall.sh", "action.sh", "ctl.sh",
        "config.default", "webroot/index.html", "skip_mount", APK_NAME}, "ZIP contents")
    check(not any(b"\r" in z.read(n) for n in z.namelist() if n != APK_NAME),
          "scripts use LF line endings")


def verify_target(systemui):
    """Every SystemUI member the hook uses must exist with exactly this signature."""
    print(f"Checking {systemui}")
    ui, kg = "Lcom/android/systemui/", "Lcom/android/keyguard/"
    clock = ui + "statusbar/policy/QSClockIndicatorView;"
    sound = ui + "statusbar/policy/QSClockBellSound;"
    callback = kg + "CarrierTextController$1;"
    info = kg + "CarrierTextManager$CarrierTextCallbackInfo;"
    tasks = ui + "shared/system/TaskStackChangeListeners;"
    listener = ui + "shared/system/TaskStackChangeListener;"
    wanted = {
        (clock, "notifyTimeChanged", f"({sound})V"),
        (sound, "TimeContentDescription", "Ljava/lang/String;"),
        (callback, "updateCarrierInfo", f"({info})V"),
        (callback, "this$0", kg + "CarrierTextController;"),
        (ui + "util/ViewController;", "mView", "Landroid/view/View;"),
        (info, "airplaneMode", "Z"),
        (info, "listOfCarriers", "[Ljava/lang/CharSequence;"),
        (info, "subscriptionIds", "[I"),
        (tasks, "INSTANCE", tasks),
        (tasks, "registerTaskStackListener", f"({listener})V"),
        (listener, "onTaskMovedToFront", "(Landroid/app/ActivityManager$RunningTaskInfo;)V"),
        (listener, "onTaskStackChangedBackground", "()V"),
    }
    found, cls, name = set(), None, None
    with zipfile.ZipFile(systemui) as z:
        for n in (n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)):
            dex = BUILD / "systemui.dex"
            dex.write_bytes(z.read(n))
            for line in run(TOOLS / "dexdump.exe", dex).splitlines():
                m = re.match(r"\s+(Class descriptor|name|type)\s+: '(.*)'", line)
                if not m:
                    continue
                if m[1] == "Class descriptor":
                    cls = m[2]
                elif m[1] == "name":
                    name = m[2]
                else:
                    found.add((cls, name, m[2]))
            dex.unlink()
    for w in sorted(wanted):
        check(w in found, f"{w[0].rsplit('/', 1)[1]}{w[1]}")
    # Optional: the hook looks for this one at run time.
    replays = (clock, "lastQSClockBellSound", sound) in found
    print(f"  --  replays the last time event: {'yes (One UI 8.5 and 9)' if replays else 'no (One UI 7)'}")


if __name__ == "__main__":
    apk_path = build_apk()
    zip_path, module_props = build_zip(apk_path)
    verify(apk_path, zip_path, module_props)
    for target in sys.argv[1:]:
        verify_target(Path(target))
    print(f"Built {zip_path} ({zip_path.stat().st_size} bytes)")
