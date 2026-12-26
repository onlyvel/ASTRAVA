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


def log_bounds(name):
    """Layout bounds as the app reports them, to compare against the picture."""
    log(f"BOUNDS {name}: " + "; ".join(f"{t or d}={list(b)}" for t, d, b in nodes() if t or d))


def diagnose_overlay():
    """Same page by three routes; only a redraw artefact would differ between them."""
    start("small-800x360")
    navigate(SECTIONS["overlay"])
    shot("diag-1-overlay-first")
    navigate(SECTIONS["performance"])
    navigate(SECTIONS["overlay"])
    shot("diag-2-overlay-after-performance")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(5)
    shot("diag-3-overlay-after-resume")
    navigate(SECTIONS["mods"])
    navigate(SECTIONS["overlay"])
    shot("diag-4-overlay-after-mods")


def idle_cpu():
    """A redraw loop would keep the app busy while nobody is touching it."""
    pid = sh("pidof dev.astrava.launcher").strip()
    if pid:
        log("IDLE " + " | ".join(sh(f"sleep 6; top -b -n 1 -q -p {pid}").split("\n")))


def capture_all(prefix):
    shot(f"{prefix}-01-home")
    idle_cpu()
    swipe(0.6, 0.85, 0.25)
    shot(f"{prefix}-02-home-scrolled")
    swipe(0.6, 0.3, 0.9)
    for index, (name, labels) in enumerate(SECTIONS.items(), start=3):
        if navigate(labels):
            shot(f"{prefix}-{index:02d}-{name}")
            if name == "overlay":
                log_bounds(prefix)


def type_into(labels, value):
    if tap(*labels):
        sh("input text " + value.replace(" ", "%s"))
        time.sleep(1)


def create_project(name, description, capture):
    if not tap("NEW PROJECT", "+ NEW PROJECT", "New project", rightmost=True):
        return
    if capture:
        shot("flow-01-create-dialog")
    type_into(["Project name"], name)
    type_into(["Description (optional)", "Description"], description)
    tap("CREATE", "Create", "Create project", rightmost=True)
    time.sleep(2)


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


def import_pack():
    make_pack()
    if not navigate(SECTIONS["resources"]):
        return
    if not tap("IMPORT PACK", "IMPORT .MCPACK", "+ IMPORT .MCPACK", rightmost=True):
        return
    time.sleep(3)
    if find(["midnight_test"], contains=True) is None:
        tap("Show roots")
        tap("Downloads", "Download")
        time.sleep(2)
    shot("flow-06-picker")
    if not tap("midnight_test", contains=True):
        sh("input keyevent 4")
    time.sleep(4)
    shot("flow-07-imported")


def seed():
    if navigate(SECTIONS["launcher"]):
        create_project("Sky Village", "Survival island resource workspace", True)
        create_project("Redstone Lab", "Testing contraptions and behaviour packs", False)
        shot("flow-02-projects")
        if tap("OPEN", "Open"):
            shot("flow-03-session-open")
        if tap("RENAME", "Rename"):
            shot("flow-04-rename-dialog")
            tap("CANCEL", "Cancel")
        # The open project's delete button is disabled, so use the lowest one.
        deletes = [box for text, desc, box in nodes() if "delete" in (text.lower(), desc.lower())]
        if deletes:
            tap_box(max(deletes, key=lambda b: b[1]))
            shot("flow-05-delete-dialog")
            tap("CANCEL", "Cancel")
    import_pack()


def emit_images():
    """Artifact storage may be full, so small JPEG copies go into the job log."""
    for name in sorted(os.listdir(OUT)):
        if not name.endswith(".png"):
            continue
        jpeg = f"{OUT}/{name[:-4]}.jpg"
        subprocess.run(["convert", f"{OUT}/{name}", "-resize", "1280x1280>", "-quality", "72", jpeg], check=False)
        if not os.path.exists(jpeg):
            continue
        data = base64.b64encode(open(jpeg, "rb").read()).decode()
        for start_at in range(0, len(data), 3000):
            print(f"@@IMG {name[:-4]} {data[start_at:start_at + 3000]}", flush=True)


def main():
    os.makedirs(OUT, exist_ok=True)
    result = adb("install", "-r", APK)
    log(result.stdout.decode(errors="replace") + result.stderr.decode(errors="replace"))
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("settings put secure show_ime_with_hard_keyboard 0")
    sh("logcat -c")
    # The slow emulator launcher can raise its own "isn't responding" dialog.
    sh("settings put global hide_error_dialogs 1")
    target = os.environ.get("PROFILE", "phone-914x411")
    try:
        if target == "diagnose":
            diagnose_overlay()
        elif target == "phone-empty":
            start("phone-914x411")
            capture_all("empty-phone")
        else:
            start(target)
            seed()
            start(target)
            capture_all(target)
            if target in ("small-800x360", "narrow-640x360"):
                sh("settings put system font_scale 1.3")
                time.sleep(3)
                start(target)
                shot("largefont-01-home")
                if navigate(SECTIONS["launcher"]):
                    shot("largefont-03-launcher")
    except Exception:
        log(traceback.format_exc())
    crash = sh("logcat -d -b crash")
    with open(f"{OUT}/crash.txt", "w") as handle:
        handle.write(crash)
    for line in sh("logcat -d -t 400").splitlines():
        if re.search(r"ColorBuffer|gralloc|EGL_|OpenGLRenderer|RenderThread|libc +: Fatal|SIGSEGV|SIGABRT", line):
            print("LOGCAT " + line[:300])
    emit_images()
    if "dev.astrava" in crash:
        print(crash)
        raise SystemExit("The app crashed during the review run")


main()
