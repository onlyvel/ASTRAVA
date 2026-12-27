"""Temporary UI review harness: drives the debug APK on an emulator."""
import base64
import json
import os
import re
import subprocess
import time
import traceback
import xml.etree.ElementTree as ET
import zipfile

OUT = "screenshots"
APK = "android/app/build/outputs/apk/debug/app-debug.apk"
ACTIVITY = "dev.astrava.launcher/dev.astrava.app.MainActivity"
# Natural (portrait) size and density. The app itself forces landscape.
PROFILES = {
    "narrow-640x360": (720, 1280, 320),
    "small-800x360": (720, 1600, 320),
    "phone-914x411": (1080, 2400, 420),
    "tablet-1280x800": (1600, 2560, 320),
}
SECTIONS = {
    "launcher": ["Launcher"],
    "resources": ["Resource Manager", "Resource Library", "Resources"],
    "mods": ["Mod Manager", "Mods"],
    "performance": ["Performance Center", "Performance", "Perf.", "Device"],
    "overlay": ["Overlay"],
    "mcp": ["MCP Connectors", "MCP"],
    "settings": ["Settings"],
    "about": ["About ASTRAVA", "About"],
}
log_lines = []


def log(message):
    print(message, flush=True)
    log_lines.append(message)


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, timeout=180)


def sh(command):
    return adb("shell", command).stdout.decode(errors="replace")


PNG_MAGIC = b"\x89PNG\r\n\x1a\n"


def grab():
    """Return PNG bytes, trying a second method when the first returns junk."""
    data = adb("exec-out", "screencap", "-p").stdout
    start_at = data.find(PNG_MAGIC)
    if start_at >= 0:
        return data[start_at:]
    log(f"exec-out screencap returned {len(data)} bytes: {data[:200]!r}")
    log(f"devices: {adb('devices').stdout!r}")
    result = sh("screencap -p /sdcard/shot.png 2>&1")
    adb("pull", "/sdcard/shot.png", "pulled.png")
    if os.path.exists("pulled.png"):
        data = open("pulled.png", "rb").read()
        os.remove("pulled.png")
        if data.startswith(PNG_MAGIC):
            return data
    log(f"file screencap also failed: {result[:200]!r}")
    target = os.path.abspath("emu-shots")
    os.makedirs(target, exist_ok=True)
    adb("emu", "screenrecord", "screenshot", target)
    time.sleep(2)
    files = sorted(os.listdir(target))
    if files:
        data = open(os.path.join(target, files[-1]), "rb").read()
        for name in files:
            os.remove(os.path.join(target, name))
        return data
    log("emulator screenshot also failed")
    return b""


def shot(name):
    data = grab()
    if data:
        with open(f"{OUT}/{name}.png", "wb") as handle:
            handle.write(data)
    log(f"shot {name} ({len(data)} bytes)")


def nodes():
    for _ in range(5):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        xml = sh("cat /sdcard/ui.xml")
        if "<hierarchy" in xml:
            found = []
            for element in ET.fromstring(xml[xml.index("<hierarchy"):]).iter("node"):
                box = [int(v) for v in re.findall(r"\d+", element.get("bounds", ""))]
                if len(box) == 4:
                    found.append((element.get("text", ""), element.get("content-desc", ""), box))
            return found
        time.sleep(1)
    return []


def find(labels, rightmost=False, contains=False):
    tree = nodes()
    for label in labels:
        hits = [
            box for text, desc, box in tree
            if (label.lower() in (text + " " + desc).lower() if contains
                else label.lower() in (text.lower(), desc.lower()))
        ]
        if hits:
            hits.sort(key=lambda b: b[0], reverse=rightmost)
            return hits[0]
    return None


def tap_box(box):
    sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}")
    time.sleep(1.5)


def tap(*labels, **options):
    box = find(labels, **options)
    if box is None:
        log(f"not found: {labels}")
        return False
    tap_box(box)
    return True


current_size = [2400, 1080]


def screen():
    """Landscape size of the active profile."""
    return tuple(current_size)


def swipe(x_fraction, from_y, to_y):
    width, height = screen()
    x = int(width * x_fraction)
    sh(f"input swipe {x} {int(height * from_y)} {x} {int(height * to_y)} 350")
    time.sleep(1.2)


def sidebar_x():
    width, _ = screen()
    box = find(["Launcher", "Resources", "Mods", "Device", "Overlay", "MCP", "Settings", "About"])
    if box and box[0] < width * 0.22:
        return (box[0] + box[2]) / 2 / width
    return 0.11


def navigate(labels):
    """Sidebar items are left of everything else; scroll the sidebar if needed."""
    if "emulator-" not in adb("devices").stdout.decode():
        raise RuntimeError("The emulator is no longer running")
    width, _ = screen()
    for direction in (None, "up", "up", "up", "down", "down", "down"):
        if direction == "up":
            swipe(sidebar_x(), 0.7, 0.35)
        elif direction == "down":
            swipe(sidebar_x(), 0.35, 0.7)
        box = find(labels)
        if box and box[0] < width * 0.22:
            tap_box(box)
            return True
    log(f"navigation failed: {labels}")
    return False


def start(profile):
    width, height, density = PROFILES[profile]
    current_size[0], current_size[1] = max(width, height), min(width, height)
    sh(f"wm size {width}x{height}")
    sh(f"wm density {density}")
    time.sleep(2)
    sh("am force-stop dev.astrava.launcher")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)






def emit_images():
    """Artifact storage may be full, so small JPEG copies go into the job log."""
    for name in sorted(os.listdir(OUT)):
        if not name.endswith(".png"):
            continue
        jpeg = f"{OUT}/{name[:-4]}.jpg"
        subprocess.run(["convert", f"{OUT}/{name}", "-resize", "1000x1000>", "-quality", "70", jpeg], check=False)
        if not os.path.exists(jpeg):
            continue
        data = base64.b64encode(open(jpeg, "rb").read()).decode()
        for start_at in range(0, len(data), 3000):
            print(f"@@IMG {name[:-4]} {data[start_at:start_at + 3000]}", flush=True)




MANIFEST = """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.mojang.minecraftpe" android:versionCode="1" android:versionName="0.0-stub">
  <application android:label="STUB (not Minecraft)" android:extractNativeLibs="false">
    <activity android:name=".MainActivity" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/>
        <category android:name="android.intent.category.LAUNCHER"/></intent-filter>
    </activity>
  </application>
</manifest>
"""
JAVA = """package com.mojang.minecraftpe;
public class MainActivity extends android.app.Activity { }
"""
# libfmod is a dependency of libminecraftpe, and JNI_OnLoad looks up a game class,
# which only works when the library is loaded through the game's class loader.
FMOD_C = "int stub_fmod(void) { return 7; }\n"
GAME_C = """
#include <jni.h>
#include <stdlib.h>
#include <android/log.h>
int stub_fmod(void);
JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
  JNIEnv *env = 0;
  if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK) abort();
  if ((*env)->FindClass(env, "com/mojang/minecraftpe/MainActivity") == 0) abort();
  __android_log_print(ANDROID_LOG_INFO, "ASTRASTUB", "stub game library loaded %d", stub_fmod());
#ifdef CRASH
  abort();
#endif
  return JNI_VERSION_1_6;
}
"""


def build_stubs():
    home = os.environ["ANDROID_HOME"]
    version = sorted(os.listdir(f"{home}/build-tools"), key=lambda v: [int(x) for x in re.findall(r"\d+", v)])[-1]
    tools = f"{home}/build-tools/{version}"
    jar = f"{home}/platforms/android-35/android.jar"
    clang = os.environ["ANDROID_NDK_HOME"] + "/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android26-clang"
    for name, flags in (("good", []), ("crash", ["-DCRASH"])):
        root = f"stub-{name}"
        os.makedirs(f"{root}/classes", exist_ok=True)
        os.makedirs(f"{root}/lib/x86_64", exist_ok=True)
        os.makedirs(f"{root}/assets", exist_ok=True)
        for file, text in (("AndroidManifest.xml", MANIFEST), ("MainActivity.java", JAVA),
                           ("fmod.c", FMOD_C), ("game.c", GAME_C), ("assets/stub.txt", "stub")):
            open(f"{root}/{file}", "w").write(text)
        run = lambda *a: subprocess.run(a, check=True, cwd=root)
        run(clang, "-shared", "-fPIC", "-Wl,-soname,libfmod.so", "-o", "lib/x86_64/libfmod.so", "fmod.c")
        run(clang, "-shared", "-fPIC", "-Wl,-soname,libminecraftpe.so", *flags, "-o",
            "lib/x86_64/libminecraftpe.so", "game.c", "-Llib/x86_64", "-lfmod", "-llog")
        run(f"{tools}/aapt2", "link", "-o", "raw.apk", "--manifest", "AndroidManifest.xml", "-A", "assets",
            "-I", jar, "--min-sdk-version", "26", "--target-sdk-version", "34")
        run("javac", "--release", "8", "-classpath", jar, "-d", "classes", "MainActivity.java")
        run(f"{tools}/d8", "--lib", jar, "--min-api", "26", "--output", ".",
            "classes/com/mojang/minecraftpe/MainActivity.class")
        run("zip", "-q", "raw.apk", "classes.dex")
        run("zip", "-q", "-0", "raw.apk", "lib/x86_64/libfmod.so", "lib/x86_64/libminecraftpe.so")
        run(f"{tools}/zipalign", "-p", "-f", "4", "raw.apk", "aligned.apk")
        if not os.path.exists("k.jks"):
            subprocess.run(["keytool", "-genkeypair", "-keystore", "k.jks", "-storepass", "android", "-keypass",
                            "android", "-alias", "k", "-keyalg", "RSA", "-validity", "2", "-dname", "CN=stub"],
                           check=True)
        run(f"{tools}/apksigner", "sign", "--ks", "../k.jks", "--ks-pass", "pass:android",
            "--out", "stub.apk", "aligned.apk")


def install(path):
    result = adb("install", "-r", path)
    log(path + ": " + result.stdout.decode(errors="replace") + result.stderr.decode(errors="replace"))


def runtime_test(tag):
    for _ in range(4):
        if find(["TEST IN-APP RUNTIME"], contains=True) is not None:
            break
        swipe(0.6, 0.85, 0.3)
    shot(f"{tag}-panel")
    if not tap("TEST IN-APP RUNTIME", contains=True):
        return
    time.sleep(25)
    shot(f"{tag}-report")
    log(f"REPORT FILE {tag}:\n" + sh("run-as dev.astrava.launcher cat files/host-probe.log"))
    log(f"SCREEN TEXT {tag}:\n" + "\n".join(text for text, _, _ in nodes() if "RESULT" in text))
    log(f"PIDS {tag}: " + sh("ps -A | grep astrava"))
    tap("CANCEL")
    time.sleep(2)


def main():
    os.makedirs(OUT, exist_ok=True)
    build_stubs()
    install(APK)
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("settings put global hide_error_dialogs 1")
    sh("logcat -c")
    try:
        time.sleep(30)
        install("stub-good/stub.apk")
        start("small-800x360")
        if find(["Wait"]):
            tap("Wait")
        shot("home")
        runtime_test("good")
        install("stub-crash/stub.apk")
        start("small-800x360")
        runtime_test("crash")
        shot("after-crash")
    except Exception:
        log(traceback.format_exc())
    log("STUB LOG: " + sh("logcat -d -s ASTRASTUB:I"))
    log("CRASHES: " + sh("logcat -d -b crash")[-3000:])
    emit_images()


if __name__ == "__main__":
    main()
