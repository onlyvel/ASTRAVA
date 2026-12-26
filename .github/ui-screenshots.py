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




def make_pack():
    manifest = {
        "format_version": 2,
        "header": {"name": "Midnight Test Pack", "description": "UI review fixture",
                   "uuid": "3f0c5a1e-7a52-4b8e-9d0f-1c2b3a4d5e6f", "version": [1, 2, 0]},
        "modules": [{"type": "resources", "uuid": "8b1d2c3e-4f5a-4b6c-8d7e-9f0a1b2c3d4e",
                     "version": [1, 2, 0]}],
    }
    with zipfile.ZipFile("midnight_test.mcpack", "w") as archive:
        archive.writestr("manifest.json", json.dumps(manifest))
    adb("push", "midnight_test.mcpack", "/sdcard/Download/midnight_test.mcpack")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE "
       "-d file:///sdcard/Download/midnight_test.mcpack")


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



STUB = "com.mojang.minecraftpe"
STUB_MANIFEST = """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.mojang.minecraftpe" android:versionCode="1" android:versionName="0.0-stub">
  <application android:label="STUB (not Minecraft)">
    <activity android:name=".Stub" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/>
        <category android:name="android.intent.category.LAUNCHER"/></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW"/>
        <category android:name="android.intent.category.DEFAULT"/>
        <data android:scheme="content" android:host="*" android:mimeType="*/*"
            android:pathPattern=".*\\.mcpack"/></intent-filter>
    </activity>
  </application>
</manifest>
"""
STUB_JAVA = """package com.mojang.minecraftpe;
import android.app.Activity; import android.os.Bundle; import android.widget.TextView;
import android.util.Log; import java.io.InputStream;
public class Stub extends Activity {
  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    String text = "STUB (not Minecraft): launched, no file";
    if (getIntent().getData() != null) {
      try (InputStream in = getContentResolver().openInputStream(getIntent().getData())) {
        byte[] buffer = new byte[4096]; long total = 0; int n;
        while ((n = in.read(buffer)) >= 0) total += n;
        text = "STUB (not Minecraft): read " + total + " bytes from " + getIntent().getData();
      } catch (Exception error) { text = "STUB (not Minecraft): read failed " + error; }
    }
    Log.i("ASTRASTUB", text);
    TextView view = new TextView(this); view.setText(text); view.setTextSize(20);
    view.setPadding(48, 96, 48, 48); setContentView(view);
  }
}
"""


def build_stub():
    home = os.environ["ANDROID_HOME"]
    tools = sorted(os.listdir(f"{home}/build-tools"), key=lambda v: [int(x) for x in re.findall(r"\d+", v)])[-1]
    tools = f"{home}/build-tools/{tools}"
    jar = f"{home}/platforms/android-35/android.jar"
    os.makedirs("stub/classes", exist_ok=True)
    open("stub/AndroidManifest.xml", "w").write(STUB_MANIFEST)
    open("stub/Stub.java", "w").write(STUB_JAVA)
    run = lambda *a: subprocess.run(a, check=True, cwd="stub")
    run(f"{tools}/aapt2", "link", "-o", "raw.apk", "--manifest", "AndroidManifest.xml", "-I", jar,
        "--min-sdk-version", "26", "--target-sdk-version", "34")
    run("javac", "--release", "8", "-classpath", jar, "-d", "classes", "Stub.java")
    run(f"{tools}/d8", "--lib", jar, "--min-api", "26", "--output", ".", "classes/com/mojang/minecraftpe/Stub.class")
    run("zip", "-q", "raw.apk", "classes.dex")
    run(f"{tools}/zipalign", "-f", "4", "raw.apk", "aligned.apk")
    run("keytool", "-genkeypair", "-keystore", "k.jks", "-storepass", "android", "-keypass", "android",
        "-alias", "k", "-keyalg", "RSA", "-validity", "2", "-dname", "CN=stub")
    run(f"{tools}/apksigner", "sign", "--ks", "k.jks", "--ks-pass", "pass:android", "--out", "stub.apk", "aligned.apk")


def install(path):
    result = adb("install", "-r", path)
    log(path + ": " + result.stdout.decode(errors="replace") + result.stderr.decode(errors="replace"))


def top():
    return sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2").strip()


def restart():
    start("small-800x360")


def clear_dialogs():
    """The emulator's own launcher sometimes reports that it is not responding."""
    for _ in range(6):
        if not tap("Wait"):
            return
        time.sleep(8)


def main():
    os.makedirs(OUT, exist_ok=True)
    install(APK)
    time.sleep(60)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(10)
    clear_dialogs()
    try:
        for attempt, delay in enumerate((0.0, 0.3, 0.8), start=1):
            sh("am force-stop dev.astrava.launcher")
            sh("input keyevent KEYCODE_HOME")
            time.sleep(3)
            sh(f"am start -n {ACTIVITY}")
            time.sleep(delay)
            shot(f"splash-{attempt}")
            time.sleep(6)
        sh("am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:dev.astrava.launcher")
        time.sleep(8)
        clear_dialogs()
        shot("app-info-icon")
        sh("input keyevent KEYCODE_HOME")
        time.sleep(5)
        clear_dialogs()
        sh("input swipe 540 1900 540 300 300")
        time.sleep(5)
        clear_dialogs()
        shot("app-drawer")
    except Exception:
        log(traceback.format_exc())
    log("CRASHES: " + sh("logcat -d -b crash")[-3000:])
    emit_images()


if __name__ == "__main__":
    main()
