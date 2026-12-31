"""Temporary UI review harness: drives the debug APK on an emulator."""
import base64
import io
import json
import os
import re
import struct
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
# Rail label first, then the title used in the "More" panel and the wide sidebar.
SECTIONS = {
    "home": ["Home"],
    "host": ["Host", "Game Host"],
    "projects": ["Projects"],
    "library": ["Library"],
    "worlds": ["Worlds"],
    "mods": ["Mod Manager", "Mods"],
    "device": ["Performance", "Device"],
    "overlay": ["Overlay"],
    "mcp": ["MCP Connectors", "MCP"],
    "settings": ["Settings"],
    "about": ["About"],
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


current_profile = ["phone-914x411"]


def dp_scale():
    return PROFILES[current_profile[0]][2] / 160


PRIMARY = {"home", "host", "projects", "library", "worlds"}


def is_compact():
    width, height = screen()
    return width / dp_scale() < 900 or height / dp_scale() < 500


def rail_nodes():
    # Compact rails sit beside the display cutout; wide ones have a wordmark on top.
    limit = (136 if is_compact() else 290) * dp_scale()
    top_edge = 0 if is_compact() else 64 * dp_scale()
    return [(t, d, box) for t, d, box in nodes()
            if (t or d) and box[2] <= limit and box[1] >= top_edge and box[0] < limit]


def rail_hit(labels):
    wanted = [label.lower() for label in labels]
    for text, desc, box in rail_nodes():
        if text.lower() in wanted or desc.lower() in wanted:
            return box
    return None


def open_more():
    slots = [box for text, _, box in rail_nodes() if text]
    if not slots:
        return False
    tap_box(max(slots, key=lambda b: b[1]))
    return True


def navigate(key):
    labels = SECTIONS[key]
    if "emulator-" not in adb("devices").stdout.decode():
        raise RuntimeError("The emulator is no longer running")
    if is_compact():
        if key in PRIMARY:
            box = rail_hit(labels)
        else:
            box = find(labels) if open_more() else None
        if box:
            tap_box(box)
            return True
    else:
        x = 100 * dp_scale() / screen()[0]
        for direction in (None, "up", "up", "down", "down"):
            if direction == "up":
                swipe(x, 0.75, 0.4)
            elif direction == "down":
                swipe(x, 0.4, 0.75)
            box = rail_hit(labels)
            if box:
                tap_box(box)
                return True
    log(f"navigation failed: {labels}")
    return False


def start(profile):
    current_profile[0] = profile
    width, height, density = PROFILES[profile]
    current_size[0], current_size[1] = max(width, height), min(width, height)
    sh(f"wm size {width}x{height}")
    sh(f"wm density {density}")
    time.sleep(2)
    sh("am force-stop dev.astrava.launcher")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)




RESOURCE_UUID = "3f0c5a1e-7a52-4b8e-9d0f-1c2b3a4d5e6f"


def manifest(name, uuid, module, version, engine, dependencies=(), module_uuid=None):
    return {
        "format_version": 2,
        "header": {"name": name, "description": "pack.description" if name == "pack.name" else name + " for review",
                   "uuid": uuid, "version": version, "min_engine_version": engine},
        "modules": [{"type": module, "uuid": module_uuid or uuid[:-1] + "0", "version": version}],
        "dependencies": list(dependencies),
    }


def zipped(entries):
    data = io.BytesIO()
    with zipfile.ZipFile(data, "w") as archive:
        for name, content in entries.items():
            archive.writestr(name, content)
    return data.getvalue()


def level_dat():
    def string(value):
        return struct.pack("<H", len(value)) + value.encode()

    def tag(kind, name):
        return bytes([kind]) + string(name)

    body = tag(10, "")
    body += tag(8, "LevelName") + string("Sky Island")
    body += tag(3, "GameType") + struct.pack("<i", 1)
    body += tag(4, "LastPlayed") + struct.pack("<q", 1_790_000_000)
    body += tag(9, "lastOpenedWithVersion") + bytes([3]) + struct.pack("<i5i", 5, 1, 21, 93, 1, 0)
    body += b"\x00"
    return struct.pack("<ii", 10, len(body)) + body


def push(name, data):
    open(name, "wb").write(data)
    adb("push", name, "/sdcard/Download/" + name)
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/" + name)


def make_content():
    # A byte order mark, a comment and language-file names: all used to be rejected.
    for label, version in (("midnight_one", [1, 0, 0]), ("midnight_two", [1, 1, 0])):
        text = "\ufeff// review fixture\n" + json.dumps(
            manifest("pack.name", RESOURCE_UUID, "resources", version, [1, 21, 0]))
        push(label + ".mcpack", zipped({
            "Midnight/manifest.json": text,
            "Midnight/texts/en_US.lang": "pack.name=Midnight Textures\npack.description=Deep navy blocks\n",
        }))
    behaviour = manifest(
        "Castle Behaviour", "aaaaaaaa-1111-4111-8111-111111111111", "data", [2, 0, 0], [1, 30, 0],
        [{"module_name": "@minecraft/server", "version": "2.0.0"},
         {"uuid": "bbbbbbbb-2222-4222-8222-222222222222", "version": [2, 0, 0]},
         {"uuid": "cccccccc-3333-4333-8333-333333333333", "version": [1, 0, 0]}])
    looks = manifest("Castle Resources", "bbbbbbbb-2222-4222-8222-222222222222", "resources", [2, 0, 0], [1, 21, 0])
    push("castle.mcaddon", zipped({
        "castle_bp.mcpack": zipped({"manifest.json": json.dumps(behaviour)}),
        "castle_rp.mcpack": zipped({"manifest.json": json.dumps(looks)}),
    }))
    push("sky.mcworld", zipped({
        "level.dat": level_dat(), "levelname.txt": "Sky Island", "db/CURRENT": "x" * 5000,
        "behavior_packs/a/manifest.json": "{}",
    }))
    push("broken.mcpack", b"this is not an archive")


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
    package="com.mojang.minecraftpe" android:versionCode="1" android:versionName="1.21.93.1">
  <application android:label="STUB (not Minecraft)">
    <activity android:name=".Stub" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/>
        <category android:name="android.intent.category.LAUNCHER"/></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW"/>
        <category android:name="android.intent.category.DEFAULT"/>
        <data android:scheme="content" android:host="*" android:mimeType="*/*"
            android:pathPattern=".*\\.mcpack"/></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW"/>
        <category android:name="android.intent.category.DEFAULT"/>
        <data android:scheme="content" android:host="*" android:mimeType="*/*"
            android:pathPattern=".*\\.mcworld"/></intent-filter>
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


def hide_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown"):
        sh("input keyevent 4")
        time.sleep(1.5)


def import_file(stem, *buttons):
    if not tap(*buttons, rightmost=True):
        return
    time.sleep(3)
    if find([stem], contains=True) is None:
        tap("Show roots")
        tap("Downloads", "Download")
        time.sleep(2)
    if not tap(stem, contains=True):
        shot("picker-problem-" + stem)
        sh("input keyevent 4")
    time.sleep(5)


def texts(tag):
    words = [t or d for t, d, _ in nodes() if t or d]
    log(f"TEXT {tag}: " + " | ".join(words)[:1500])


def back_to_app():
    for _ in range(3):
        if "dev.astrava.launcher" in top():
            return
        sh("input keyevent 4")
        time.sleep(2)


def step(name, action):
    try:
        action()
    except Exception:
        log(f"FAILED {name}: " + traceback.format_exc()[-1500:])


def press_back():
    sh("input keyevent 4")
    time.sleep(1.5)


def tap_row(word):
    return tap(word) or tap(word, contains=True)


def visit(key, name, settle=0):
    if navigate(key):
        time.sleep(settle)
        shot(name)
        return True
    return False


def library_flow():
    if not visit("library", "p-library-empty"):
        return
    import_file("castle", "Choose a pack", "Import")
    shot("p-library-imported")
    texts("castle import")
    import_file("midnight_one", "Import")
    import_file("midnight_two", "Import")
    import_file("broken", "Import")
    shot("p-library-error")
    texts("broken import")
    tap("Dismiss")
    tap_row("Castle Behaviour")
    shot("p-library")
    swipe(0.85, 0.7, 0.3)
    shot("p-library-inspector-scrolled")
    texts("library")
    if tap("Send to Minecraft"):
        time.sleep(3)
        shot("p-library-stub")
        back_to_app()
        time.sleep(2)
        shot("p-library-sent")
        tap("Dismiss")
    if tap("Remove from ASTRA"):
        shot("p-remove-dialog")
        tap("Cancel")
    if tap("Size"):
        shot("p-library-sorted")


def worlds_flow():
    if not visit("worlds", "p-worlds-empty"):
        return
    import_file("sky", "Choose a world", "Import world")
    shot("p-worlds")
    texts("worlds")
    tap("Dismiss")
    shot("p-worlds-clean")
    if tap("Rename"):
        shot("p-rename-dialog")
        tap("Cancel")
        hide_keyboard()


def type_project(name, opener):
    if not tap(opener):
        return
    tap("Project name")
    sh(f"input text {name}")
    time.sleep(1)
    hide_keyboard()
    shot("p-create-dialog")
    tap("Create")
    time.sleep(2)


def projects_flow():
    if not visit("projects", "p-projects-empty"):
        return
    type_project("Nightfall%sServer", "Create first project")
    type_project("Atlas", "New project")
    tap("Dismiss")
    shot("p-projects")
    tap_row("Nightfall Server")
    if tap("Open session"):
        time.sleep(2)
        shot("p-projects-open")
        texts("projects")
        tap("Dismiss")


def home_flow():
    if not visit("home", "p-home"):
        return
    texts("home")
    if tap("LAUNCH MINECRAFT"):
        time.sleep(4)
        shot("p-launch-stub")
        back_to_app()
        time.sleep(2)
        shot("p-home-launched")
    if tap_row("Sky Island"):
        shot("p-home-to-world")


def pages_flow():
    if visit("host", "p-host"):
        swipe(0.85, 0.7, 0.3)
        shot("p-host-scrolled")
        if tap("Run static runtime check"):
            time.sleep(8)
            shot("p-runtime-dialog")
            tap("Cancel")
    if open_more():
        shot("p-more")
        press_back()
    for key in ("mods", "device", "overlay", "mcp", "about"):
        visit(key, f"p-{key}", settle=1)
    if visit("settings", "p-settings"):
        tap("Animations")
        shot("p-settings-toggled")
        tap("Animations")
        for category in ("Storage", "Diagnostics", "Privacy"):
            if tap(category):
                shot(f"p-settings-{category.lower()}")
        if tap("Diagnostics") and tap("View log"):
            shot("p-log-dialog")
            tap("Close")


def narrow_flow(tag):
    if visit("home", f"{tag}-home"):
        swipe(0.5, 0.8, 0.25)
        shot(f"{tag}-home-scrolled")
    for key, row in (("library", "Castle Behaviour"), ("worlds", "Sky Island"), ("projects", "Atlas")):
        if visit(key, f"{tag}-{key}") and tap_row(row):
            shot(f"{tag}-{key}-dialog")
            press_back()


def main():
    os.makedirs(OUT, exist_ok=True)
    build_stub()
    install(APK)
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("settings put secure show_ime_with_hard_keyboard 0")
    sh("settings put global hide_error_dialogs 1")
    sh("logcat -c")

    def fill():
        navigate("library")
        import_file("castle", "Choose a pack", "Import")
        import_file("midnight_one", "Import")
        tap("Dismiss")
        tap_row("Castle Behaviour")
        shot("p-library")
        visit("worlds", "p-worlds-empty")
        import_file("sky", "Choose a world", "Import world")
        tap("Dismiss")
        shot("p-worlds")
        if tap("Rename"):
            tap("Cancel")
            hide_keyboard()
        visit("projects", "p-projects-empty")
        type_project("Atlas", "Create first project")
        tap("Dismiss")
        tap_row("Atlas")
        shot("p-projects")
        if tap("Open session"):
            time.sleep(2)
            tap("Dismiss")

    def phone():
        visit("home", "p-home")
        if tap("Turn the island"):
            shot("p-home-turned")
        texts("home")
        visit("host", "p-host")
        if open_more():
            shot("p-more")
            press_back()
        visit("overlay", "p-overlay", settle=1)
        if visit("settings", "p-settings") and tap("Diagnostics") and tap("View log"):
            shot("p-log-dialog")
            tap("Close")

    try:
        install("stub/stub.apk")
        make_content()
        start("phone-914x411")
        shot("p-home-empty")
        step("fill", fill)
        step("phone", phone)

        start("narrow-640x360")

        def narrow():
            visit("home", "n-home")
            if visit("library", "n-library") and tap_row("Castle Behaviour"):
                shot("n-library-dialog")
                press_back()

        step("narrow", narrow)

        sh("settings put system font_scale 1.3")
        start("narrow-640x360")
        step("large text", lambda: visit("home", "f-home"))
        sh("settings put system font_scale 1.0")

        start("tablet-1280x800")

        def tablet():
            for key in ("home", "library", "worlds", "projects"):
                visit(key, f"t-{key}", settle=1)

        step("tablet", tablet)
    except Exception:
        log(traceback.format_exc())
    log("CRASHES: " + sh("logcat -d -b crash")[-4000:])
    emit_images()


if __name__ == "__main__":
    main()
