"""Walks Curfew's first-time setup on an emulator and photographs every screen."""
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APK, OUT = sys.argv[1], pathlib.Path(sys.argv[2])
OUT.mkdir(parents=True, exist_ok=True)
PKG = "studio.hypertext.curfew"
# First match wins. "Scan code" and account buttons are left out on purpose.
PRESS = [
    "I heard it", "Allow", "Get started", "Make my code", "Make code", "Play alarm preview", "Test alarm sound",
    "Turn up alarm volume", "I understand", "Continue", "Skip for now",
]
count = 0


def adb(*args: str) -> bytes:
    return subprocess.run(["adb", *args], capture_output=True, check=False).stdout


def nodes() -> list[tuple[str, tuple[int, int]]]:
    for _ in range(5):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        text = adb("exec-out", "cat", "/sdcard/ui.xml")
        try:
            root = ET.fromstring(text)
        except ET.ParseError:
            time.sleep(1)
            continue
        found = []
        for node in root.iter("node"):
            label = node.get("text") or node.get("content-desc") or ""
            box = [int(n) for n in re.findall(r"\d+", node.get("bounds", ""))]
            if (label or node.get("class", "").endswith("EditText")) and len(box) == 4:
                found.append((label or "<field>", ((box[0] + box[2]) // 2, (box[1] + box[3]) // 2)))
        return found
    return []


def shot(name: str) -> None:
    global count
    count += 1
    (OUT / f"{count:02d}-{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def tap(point: tuple[int, int]) -> None:
    adb("shell", "input", "tap", str(point[0]), str(point[1]))


print(adb("install", "-r", APK))
adb("shell", "pm", "grant", PKG, "android.permission.POST_NOTIFICATIONS")
adb("shell", "appops", "set", PKG, "USE_FULL_SCREEN_INTENT", "allow")
adb("shell", "appops", "set", PKG, "SCHEDULE_EXACT_ALARM", "allow")
adb("shell", "settings", "put", "global", "sysui_demo_allowed", "1")
adb("shell", "cmd", "uimode", "night", "no")
adb("shell", "monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
time.sleep(12)
made_code = False
last, same = None, 0
for _ in range(40):
    time.sleep(3)
    seen = nodes()
    labels = [label for label, _ in seen]
    print(labels, flush=True)
    same = same + 1 if labels == last else 0
    if labels != last:
        shot(re.sub(r"[^a-z0-9]+", "-", (labels or ["blank"])[0].lower())[:40].strip("-"))
    last = labels
    if "Turn on alarm" in labels:
        adb("shell", "cmd", "uimode", "night", "yes")
        time.sleep(6)
        shot("review-dark")
        adb("shell", "cmd", "uimode", "night", "no")
        time.sleep(4)
        adb("shell", "input", "swipe", "500", "1700", "500", "600")
        time.sleep(2)
        shot("review-scrolled")
        break
    where = dict(reversed(seen))
    if "Print" in where:
        made_code = True
        adb("shell", "input", "keyevent", "BACK")
        time.sleep(2)
        adb("shell", "input", "keyevent", "BACK")
        continue
    if "Make code" in where:
        if made_code:
            adb("shell", "input", "keyevent", "BACK")
            continue
        field = next((point for label, point in seen if label in ("<field>", "Place")), None)
        if field:
            tap(field)
            time.sleep(1)
            adb("shell", "input", "text", "Bathroom")
            time.sleep(1)
            adb("shell", "input", "keyevent", "ESCAPE")
            time.sleep(1)
            shot("place-name")
            where = dict(reversed(nodes()))
            if "Make code" in where:
                tap(where["Make code"])
            continue
    choices = ["Skip for now"] + PRESS if made_code else PRESS
    target = next((where[text] for text in choices if text in where), None)
    if target and same < 2:
        tap(target)
    elif same >= 2:
        adb("shell", "input", "swipe", "500", "1700", "500", "600")
    if same > 5:
        break
