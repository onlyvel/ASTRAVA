"""Temporary review harness: drives the test build on an emulator against the review catalog."""
import base64
import json
import os
import re
import subprocess
import time
import traceback
import urllib.request
import xml.etree.ElementTree as ET

OUT = "screenshots"
APK = "android/app/build/outputs/apk/debug/app-debug.apk"
PACKAGE = "dev.astrava.launcher"
ACTIVITY = f"{PACKAGE}/dev.astrava.app.MainActivity"
FIXTURES = "/tmp/fixtures"
PROFILES = {
    "phone": (1080, 2400, 420),
    "narrow": (720, 1280, 320),
    "tablet": (1600, 2560, 320),
}
NAV = {
    "home": ["Home"],
    "discover": ["Discover", "Resource Center"],
    "content": ["Content", "Content Manager"],
    "projects": ["Projects"],
    "settings": ["Settings"],
}
PNG_MAGIC = b"\x89PNG\r\n\x1a\n"
results = []


def log(message):
    print(message, flush=True)


def check(name, passed, detail=""):
    results.append((name, bool(passed)))
    log(f"CHECK {'PASS' if passed else 'FAIL'} {name} {detail}")


def adb(*args):
    return subprocess.run(["adb", *args], capture_output=True, timeout=180)


def sh(command):
    return adb("shell", command).stdout.decode(errors="replace")


def grab():
    data = adb("exec-out", "screencap", "-p").stdout
    start_at = data.find(PNG_MAGIC)
    if start_at >= 0:
        return data[start_at:]
    sh("screencap -p /sdcard/shot.png")
    adb("pull", "/sdcard/shot.png", "pulled.png")
    if os.path.exists("pulled.png"):
        data = open("pulled.png", "rb").read()
        os.remove("pulled.png")
        return data if data.startswith(PNG_MAGIC) else b""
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


def words(tree=None):
    return " | ".join(t or d for t, d, _ in (tree or nodes()) if t or d)


def texts(tag):
    log(f"TEXT {tag}: {words()[:1800]}")


def has(part):
    return part.lower() in words().lower()


def wait_for(part, timeout=30):
    end = time.time() + timeout
    while time.time() < end:
        if has(part):
            return True
        time.sleep(1)
    log(f"timed out waiting for {part!r}")
    return False


def find(labels, contains=False, rightmost=False, lowest=False):
    tree = nodes()
    for label in labels:
        hits = [
            box for text, desc, box in tree
            if (label.lower() in (text + " " + desc).lower() if contains
                else label.lower() in (text.lower(), desc.lower()))
        ]
        if hits:
            if lowest:
                hits.sort(key=lambda b: -b[1])
            else:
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


def tap_tab(label):
    """Taps a library view, scrolling the tab row when the view is off screen."""
    anchor = find(["Import"], rightmost=True)
    width, _ = screen()
    for start, end in (None, None), (0.6, 0.25), (0.25, 0.7), (0.25, 0.7):
        if start is not None and anchor is not None:
            y = (anchor[1] + anchor[3]) // 2
            sh(f"input swipe {int(width * start)} {y} {int(width * end)} {y} 300")
            time.sleep(1)
        box = find([label]) or (find([label], contains=True) if len(label) > 3 else None)
        if box is not None:
            tap_box(box)
            return True
    log(f"tab not found: {label}")
    return False


profile = ["phone"]
font = [1.0]


def screen():
    width, height, _ = PROFILES[profile[0]]
    return max(width, height), min(width, height)


def dp_scale():
    return PROFILES[profile[0]][2] / 160


def swipe(x_fraction, from_y, to_y):
    width, height = screen()
    x = int(width * x_fraction)
    sh(f"input swipe {x} {int(height * from_y)} {x} {int(height * to_y)} 400")
    time.sleep(1.2)


def reveal(label, x=0.4, tries=7, contains=False):
    """Scrolls the pane at x until the label is on screen."""
    for _ in range(tries):
        if find([label], contains=contains):
            return True
        swipe(x, 0.72, 0.38)
    for _ in range(tries * 2):
        swipe(x, 0.38, 0.72)
        if find([label], contains=contains):
            return True
    log(f"could not scroll to {label!r}")
    return False


def nav(key):
    width, height = screen()
    compact = width / dp_scale() < 900 or height / dp_scale() < 500
    limit = (100 if compact else 220) * dp_scale()
    inset = 60 * dp_scale()
    wanted = [label.lower() for label in NAV[key]]
    for _ in range(3):
        for text, desc, box in nodes():
            if box[2] <= limit + inset and box[0] < limit and (text.lower() in wanted or desc.lower() in wanted):
                tap_box(box)
                return True
        sh("input keyevent 4")
        time.sleep(1.5)
        if PACKAGE not in top():
            sh(f"am start -W -n {ACTIVITY}")
            time.sleep(3)
    log(f"navigation failed: {key}")
    return False


def start(name, scale=1.0):
    profile[0] = name
    font[0] = scale
    width, height, density = PROFILES[name]
    sh(f"wm size {width}x{height}")
    sh(f"wm density {density}")
    sh(f"settings put system font_scale {scale}")
    time.sleep(2)
    sh(f"am force-stop {PACKAGE}")
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(8)


def top():
    return sh("dumpsys activity activities | grep -E 'ResumedActivity' | head -2").strip()


def back():
    sh("input keyevent 4")
    time.sleep(1.5)


def hide_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method | grep mInputShown"):
        back()


def type_into(label, value, x=0.4):
    if not reveal(label, x=x) or not tap(label):
        return False
    sh("input text '" + value.replace(" ", "%s") + "'")
    time.sleep(1)
    hide_keyboard()
    return True


def pick(stem):
    """Chooses a file in the system picker."""
    time.sleep(3)
    if find([stem], contains=True) is None:
        tap("Show roots")
        tap("Downloads", "Download")
        time.sleep(2)
    if find([stem], contains=True) is None:
        swipe(0.6, 0.8, 0.3)
    if not tap(stem, contains=True):
        shot("picker-problem-" + stem)
        back()
        return False
    time.sleep(4)
    return True


def push(name):
    adb("push", f"{FIXTURES}/{name}", f"/sdcard/Download/{name}")
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{name}")


def step(name, action):
    log(f"--- {name}")
    try:
        action()
    except Exception:
        log(f"FAILED {name}: " + traceback.format_exc()[-1500:])
        check(f"step {name} ran", False)
    if "Application Not Responding" in words() or "keeps stopping" in words():
        shot(f"anr-{name}")
        check(f"no system error dialog after {name}", False)


def server_log():
    try:
        return open("/tmp/stack.log").read()
    except OSError:
        return ""


def open_project(name):
    nav("discover")
    if find(["Back to the list"]):
        tap("Back to the list")
    tap("Discover", rightmost=True)
    if not wait_for("Trending this week"):
        return False
    for _ in range(4):
        box = find([name])
        if box:
            tap_box(box)
            return wait_for("Compatibility") or wait_for("Overview", 5)
        swipe(0.4, 0.75, 0.35)
    log(f"project not listed: {name}")
    return False


def press_download():
    tap("Download")
    if find(["Allow"]):
        shot("p-notification-permission")
        tap("Allow")


# ---------------------------------------------------------------- flows

def home_flow():
    shot("p-home-empty")
    texts("home")


def discover_flow():
    nav("discover")
    check("discover lists projects from the catalog", wait_for("Trending this week") and has("Midnight Textures"))
    time.sleep(3)
    shot("p-discover")
    texts("discover")
    swipe(0.5, 0.8, 0.25)
    shot("p-discover-scrolled")
    swipe(0.5, 0.3, 0.9)


def browse_flow():
    nav("discover")
    tap("Browse")
    wait_for("Most downloaded")
    time.sleep(2)
    shot("p-browse")
    tap("Worlds", lowest=True)
    time.sleep(3)
    check("category filter narrows the list", has("Sky Island") and not has("Castle Pack"))
    shot("p-browse-worlds")
    tap("All categories")
    time.sleep(2)
    box = find(["Search projects"])
    if box:
        tap_box(box)
        sh("input text lantern")
        time.sleep(3)
        hide_keyboard()
        check("search finds by name", has("Lantern Lights") and not has("Sky Island"))
        shot("p-browse-search")
        sh("input keyevent 123")
        for _ in range(8):
            sh("input keyevent 67")
        tap("Search projects")
        sh("input text zzzz")
        time.sleep(3)
        hide_keyboard()
        check("empty search says so", has("No projects match"))
        shot("p-browse-none")
        for _ in range(8):
            sh("input keyevent 67")
        time.sleep(2)
    tap("Discover", rightmost=True)


def details_flow():
    check("project page opens", open_project("Midnight Textures"))
    time.sleep(6)
    shot("p-project-overview")
    texts("project overview")
    swipe(0.35, 0.8, 0.3)
    shot("p-project-overview-scrolled")
    tap("Versions", contains=True)
    time.sleep(3)
    check("release history is listed", has("v1.2") and has("v1.1"))
    shot("p-project-versions")
    press_download()
    check("download reaches the library", wait_for("In your library", 40))
    shot("p-project-done")
    texts("after download")
    tap("Back to the list")


def multiple_assets_flow():
    if not open_project("Castle Pack"):
        return
    time.sleep(4)
    shot("p-castle")
    tap("Download")
    check("a release with two files asks which", wait_for("Which file?", 10))
    shot("p-which-file")
    tap("Download", lowest=True)
    check("chosen add-on is imported", wait_for("In your library", 40))
    shot("p-castle-done")
    tap("Back to the list")


def interrupted_flow():
    if not open_project("Lantern Lights"):
        return
    time.sleep(3)
    press_download()
    done = wait_for("In your library", 60)
    check("a cut download resumes by itself", done)
    log_text = server_log()
    resumed = re.search(r"lantern\.mcpack range=bytes=([1-9]\d*)-", log_text)
    check("the retry asked only for the rest", resumed, resumed.group(1) if resumed else "")
    shot("p-lantern-done")
    tap("Back to the list")


def pause_flow():
    if not open_project("Sky Island"):
        return
    time.sleep(3)
    press_download()
    time.sleep(3)
    shot("p-sky-downloading")
    texts("downloading")
    tap("Pause download")
    time.sleep(3)
    check("pause keeps what arrived", has("Paused at"))
    shot("p-sky-paused")
    nav("content")
    shot("p-content-tabs")
    tap_tab("Downloads")
    time.sleep(2)
    check("paused download is listed in Content Manager", has("Sky Island") and has("Paused at"))
    shot("p-content-downloads-paused")
    tap("Resume download")
    time.sleep(2)
    sh("input keyevent 3")
    time.sleep(2)
    sh("cmd statusbar expand-notifications")
    time.sleep(2)
    shot("p-notification")
    texts("notification shade")
    check("the download keeps a notification while away", has("ASTRA") or has("Sky Island"))
    sh("cmd statusbar collapse")
    time.sleep(40)
    sh(f"am start -W -n {ACTIVITY}")
    time.sleep(4)
    nav("content")
    tap_tab("Downloads")
    time.sleep(2)
    check("download finished while the app was away", has("Completed") and not has("Paused at"))
    log_text = server_log()
    check("resume after pause used a range request", re.search(r"sky\.mcworld range=bytes=[1-9]\d*-", log_text))
    shot("p-content-downloads")
    texts("downloads history")


def mismatch_flow():
    if not open_project("Broken Mirage"):
        return
    time.sleep(3)
    press_download()
    check("a file that differs from the listing is refused", wait_for("checksum differs", 40))
    shot("p-mirage-failed")
    tap("Back to the list")


def content_flow():
    nav("content")
    tap_tab("All")
    time.sleep(2)
    listed = words()
    for name in ("Midnight Textures", "Castle Behaviour", "Sky Island", "Lantern Lights"):
        check(f"Content Manager holds {name}", name.lower() in listed.lower())
    check("refused file is not in the library", "broken mirage" not in listed.lower())
    shot("p-content-all")
    tap_tab("Resource packs")
    time.sleep(1)
    shot("p-content-resource-packs")
    tap_tab("Worlds")
    time.sleep(1)
    shot("p-content-worlds")
    tap_tab("All")
    tap("Search your library")
    sh("input text castle")
    time.sleep(2)
    hide_keyboard()
    check("library search narrows", has("Castle Behaviour") and not has("Lantern Lights"))
    shot("p-content-search")
    tap("Search your library", rightmost=True)
    time.sleep(1)
    tap("Midnight Textures")
    shot("p-content-selected")
    if tap("Rename"):
        time.sleep(1)
        shot("p-rename-dialog")
        tap("Name in ASTRA", contains=True)
        sh("input keycombination 113 29")
        sh("input text 'Navy%sStone'")
        time.sleep(1)
        hide_keyboard()
        tap("Save")
        time.sleep(3)
        check("rename shows in the list", has("Navy Stone"))
        shot("p-renamed")
    tap("Lantern Lights")
    if tap("Remove from ASTRA"):
        shot("p-remove-dialog")
        tap("Remove", lowest=True)
        time.sleep(3)
        check("removed pack leaves the list", not find(["Lantern Lights"]))
    push("local-pebble.mcpack")
    tap("Import")
    pick("local-pebble")
    check("a file from the device imports", wait_for("Pebble Paths", 20))
    shot("p-imported")
    tap("Imports", contains=True)
    time.sleep(2)
    check("import history records it", has("Pebble Paths") or has("local-pebble"))
    shot("p-content-imports")
    texts("imports")


def projects_flow():
    push("river-icon.png")
    nav("projects")
    wait_for("New project", 15)
    shot("p-projects-empty")
    tap("New project")
    time.sleep(2)
    shot("p-editor-empty")
    type_into("Public GitHub repository", "github.com/newcomer/river-biomes")
    tap("Check")
    check("repository check passes", wait_for("can be published", 20))
    time.sleep(1)
    shot("p-editor-checked")
    texts("editor checked")
    if reveal("Choose icon"):
        tap("Choose icon")
        pick("river-icon")
    type_into("Summary", "Rivers that wind through new biomes.")
    type_into("Description", "Adds river biomes with new rocks, reeds and quiet water.")
    if reveal("Add-ons"):
        tap("Add-ons")
    reveal("Screenshots", contains=True)
    shot("p-editor-filled")
    texts("editor filled")
    tap("Publish")
    check("publishing without proof of ownership is refused", wait_for(".astra-verify", 20) and wait_for("try again", 10))
    shot("p-editor-not-verified")
    line = None
    for _ in range(5):
        found = [t for t, _, _ in nodes() if t.startswith("astra-verify=")]
        if found:
            line = found[0].strip()
            break
        swipe(0.85, 0.72, 0.4)
    check("ownership line is shown", line)
    if line:
        shot("p-editor-ownership")
        body = json.dumps({"repo": "newcomer/river-biomes", "line": line}).encode()
        urllib.request.urlopen("http://127.0.0.1:54341/admin/verify", body, timeout=20).read()
        tap("Publish")
        check("project publishes once the line is committed", wait_for("It is now listed", 30))
        time.sleep(3)
        shot("p-projects-published")
        texts("my projects")
        swipe(0.85, 0.75, 0.3)
        shot("p-projects-stats")
        if reveal("Unpublish", x=0.85):
            tap("Unpublish")
            check("unpublish", wait_for("no longer listed", 20))
            shot("p-projects-unpublished")
        if reveal("Publish", x=0.85):
            tap("Publish")
            check("publish again", wait_for("Published.", 20))
        if tap("Edit"):
            time.sleep(2)
            if reveal("Project name"):
                tap("Project name", contains=True)
                sh("input keyevent 123")
                sh("input text 'Two'")
                time.sleep(1)
                hide_keyboard()
            shot("p-editor-edit")
            tap("Save changes")
            check("metadata update", wait_for("Changes published", 30))
            shot("p-projects-updated")
    tap("New project")
    time.sleep(2)
    type_into("Public GitHub repository", "github.com/newcomer/sketches")
    type_into("Project name", "Cave Sketches")
    type_into("Summary", "An unfinished idea for caves.")
    if reveal("Worlds"):
        tap("Worlds")
    tap("Save draft")
    check("draft saves on the device", wait_for("Draft saved", 15))
    shot("p-editor-draft")
    tap("Back to my projects")
    time.sleep(2)
    check("draft is listed", has("Cave Sketches") and has("Draft on this device"))
    shot("p-projects-with-draft")
    tap("Cave Sketches")
    if reveal("Delete draft", x=0.85):
        tap("Delete draft")
        tap("Delete", lowest=True)
        time.sleep(2)
        check("draft deletes", not has("Cave Sketches") or has("Draft deleted"))
    tap("River Biomes", contains=True)
    if reveal("Delete listing", x=0.85):
        tap("Delete listing")
        shot("p-delete-listing-dialog")
        tap("Delete", lowest=True)
        check("listing deletes", wait_for("repository is unchanged", 20))
        shot("p-projects-deleted")
    tap("Workspaces")
    time.sleep(2)
    shot("p-workspaces")


def settings_flow():
    nav("settings")
    time.sleep(2)
    shot("p-settings-tools")
    texts("settings")
    if tap("Performance"):
        time.sleep(2)
        shot("p-tool-performance")
        back()
    for category in ("Storage", "Diagnostics", "Privacy"):
        if tap(category):
            time.sleep(1)
            shot(f"p-settings-{category.lower()}")
    nav("home")
    time.sleep(3)
    shot("p-home-filled")
    texts("home filled")


def offline_flow():
    adb("reverse", "--remove-all")
    nav("discover")
    tap("Refresh")
    time.sleep(6)
    shot("p-offline-discover")
    texts("offline discover")
    tap("Browse")
    time.sleep(2)
    tap("Refresh")
    time.sleep(6)
    check("browse explains that the catalog is unreachable", has("Could not reach the catalog"))
    shot("p-offline-browse")
    reverse()
    tap("Refresh")
    check("browse recovers when the catalog is back", wait_for("Midnight Textures", 20))
    tap("Discover", rightmost=True)


def layout_flow(tag):
    nav("home")
    time.sleep(2)
    shot(f"{tag}-home")
    nav("discover")
    wait_for("Trending this week", 20)
    time.sleep(2)
    shot(f"{tag}-discover")
    tap("Browse")
    time.sleep(3)
    shot(f"{tag}-browse")
    tap("Discover", rightmost=True)
    if open_project("Midnight Textures"):
        time.sleep(5)
        shot(f"{tag}-project")
        tap("Versions", contains=True)
        time.sleep(2)
        shot(f"{tag}-versions")
        tap("Back to the list")
    nav("content")
    time.sleep(2)
    shot(f"{tag}-content")
    if find(["Castle Behaviour"]) and tap("Castle Behaviour"):
        shot(f"{tag}-content-item")
        if tag == "n":
            back()
    for _ in range(3):
        if find(["Imports"]):
            break
        width, height = screen()
        sh(f"input swipe {int(width * 0.5)} {int(height * 0.14)} {int(width * 0.2)} {int(height * 0.14)} 300")
        time.sleep(1)
    tap("Imports")
    time.sleep(2)
    shot(f"{tag}-imports")
    nav("projects")
    tap("My projects")
    time.sleep(2)
    shot(f"{tag}-projects")
    if tap("New project"):
        time.sleep(2)
        shot(f"{tag}-editor")
        swipe(0.5, 0.8, 0.3)
        shot(f"{tag}-editor-scrolled")
        tap("Back to my projects")
    nav("settings")
    time.sleep(2)
    shot(f"{tag}-settings")


def reverse():
    for port in (54340, 54341):
        adb("reverse", f"tcp:{port}", f"tcp:{port}")


def emit_images():
    """Small JPEG copies go into the job log, which is always retrievable."""
    for name in sorted(os.listdir(OUT)):
        if not name.endswith(".png"):
            continue
        jpeg = f"{OUT}/{name[:-4]}.jpg"
        subprocess.run(["convert", f"{OUT}/{name}", "-resize", "960x960>", "-quality", "68", jpeg], check=False)
        if not os.path.exists(jpeg):
            continue
        data = base64.b64encode(open(jpeg, "rb").read()).decode()
        for start_at in range(0, len(data), 4000):
            print(f"@@IMG {name[:-4]} {data[start_at:start_at + 4000]}", flush=True)


def main():
    os.makedirs(OUT, exist_ok=True)
    log("install: " + adb("install", "-r", APK).stdout.decode(errors="replace"))
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("settings put secure show_ime_with_hard_keyboard 0")
    sh("settings put global hide_error_dialogs 1")
    reverse()
    sh("logcat -c")
    try:
        start("phone")
        step("home", home_flow)
        step("discover", discover_flow)
        step("browse", browse_flow)
        step("details", details_flow)
        step("multiple assets", multiple_assets_flow)
        step("interrupted", interrupted_flow)
        step("pause", pause_flow)
        step("mismatch", mismatch_flow)
        step("content", content_flow)
        step("projects", projects_flow)
        step("settings", settings_flow)
        step("offline", offline_flow)

        start("narrow")
        reverse()
        step("narrow", lambda: layout_flow("n"))
        start("narrow", 1.3)
        step("large text", lambda: layout_flow("f"))
        start("tablet")
        step("tablet", lambda: layout_flow("t"))
    except Exception:
        log(traceback.format_exc())
    log("CRASHES: " + sh("logcat -d -b crash")[-5000:])
    log("APPLOG: " + sh("logcat -d | grep -iE 'astra|AndroidRuntime' | grep -E ' E | W ' | tail -60")[-6000:])
    log("SERVER LOG:\n" + server_log()[-4000:])
    emit_images()
    log("SUMMARY " + json.dumps({"passed": sum(ok for _, ok in results), "failed": [n for n, ok in results if not ok]}))


if __name__ == "__main__":
    main()
