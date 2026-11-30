#!/usr/bin/env python3
"""UIAutomator-based demo tour runner for CleanOutFridge over Wi-Fi / USB ADB.

Every tap and swipe resolves exact element center coordinates from
`adb shell uiautomator dump /sdcard/ui.xml && adb shell cat /sdcard/ui.xml`
instead of guessing hardcoded pixel coordinates.
"""

from __future__ import annotations

import argparse
import base64
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass

PACKAGE_NAME = "com.example.cleanoutfridge"
MAIN_ACTIVITY = f"{PACKAGE_NAME}/.MainActivity"
CLIPBOARD_RECEIVER = f"{PACKAGE_NAME}/.debug.DemoClipboardReceiver"
REMOTE_UI_XML = "/sdcard/ui.xml"
BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


@dataclass(frozen=True)
class UiNode:
    text: str
    content_desc: str
    resource_id: str
    class_name: str
    clickable: bool
    bounds: tuple[int, int, int, int]

    @property
    def center(self) -> tuple[int, int]:
        x1, y1, x2, y2 = self.bounds
        return ((x1 + x2) // 2, (y1 + y2) // 2)


def run_adb(*args: str, check: bool = True) -> subprocess.CompletedProcess[bytes]:
    cmd = ["adb", *args]
    proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if check and proc.returncode != 0:
        err = proc.stderr.decode("utf-8", errors="replace").strip()
        raise RuntimeError(f"Command {' '.join(cmd)} failed ({proc.returncode}): {err}")
    return proc


def get_screen_size() -> tuple[int, int]:
    out = run_adb("shell", "wm", "size").stdout.decode("utf-8", errors="replace")
    m = re.search(r"(\d+)x(\d+)", out)
    if not m:
        raise RuntimeError(f"Could not parse screen size from: {out!r}")
    return int(m.group(1)), int(m.group(2))


def dump_ui_xml(max_retries: int = 3, retry_sleep: float = 1.0) -> ET.Element:
    last_err = ""
    for attempt in range(1, max_retries + 1):
        dump_proc = run_adb("shell", "uiautomator", "dump", REMOTE_UI_XML, check=False)
        dump_out = (
            dump_proc.stdout.decode("utf-8", errors="replace")
            + dump_proc.stderr.decode("utf-8", errors="replace")
        ).strip()
        if dump_proc.returncode == 0 and "UI hierchary dumped" in dump_out:
            xml_bytes = run_adb("shell", "cat", REMOTE_UI_XML).stdout
            try:
                return ET.fromstring(xml_bytes.decode("utf-8", errors="replace"))
            except ET.ParseError as exc:
                last_err = f"XML parse error: {exc}"
        else:
            last_err = dump_out or f"exit {dump_proc.returncode}"
        if attempt < max_retries:
            time.sleep(retry_sleep)
    raise RuntimeError(f"uiautomator dump failed after {max_retries} attempts: {last_err}")


def iter_nodes(root: ET.Element) -> list[UiNode]:
    nodes: list[UiNode] = []
    for elem in root.iter("node"):
        m = BOUNDS_RE.fullmatch(elem.attrib.get("bounds", ""))
        if not m:
            continue
        bounds = (int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4)))
        nodes.append(
            UiNode(
                text=elem.attrib.get("text", ""),
                content_desc=elem.attrib.get("content-desc", ""),
                resource_id=elem.attrib.get("resource-id", ""),
                class_name=elem.attrib.get("class", ""),
                clickable=elem.attrib.get("clickable", "false") == "true",
                bounds=bounds,
            )
        )
    return nodes


def find_nodes(
    root: ET.Element,
    *,
    text: str | None = None,
    text_contains: str | None = None,
    content_desc: str | None = None,
    content_desc_contains: str | None = None,
    resource_id_contains: str | None = None,
    class_name: str | None = None,
) -> list[UiNode]:
    matches: list[UiNode] = []
    for node in iter_nodes(root):
        if text is not None and node.text != text:
            continue
        if text_contains is not None and text_contains not in node.text:
            continue
        if content_desc is not None and node.content_desc != content_desc:
            continue
        if content_desc_contains is not None and content_desc_contains not in node.content_desc:
            continue
        if resource_id_contains is not None and resource_id_contains not in node.resource_id:
            continue
        if class_name is not None and node.class_name != class_name:
            continue
        matches.append(node)
    return matches


def find_node(root: ET.Element, *, index: int = 0, **criteria) -> UiNode | None:
    matches = find_nodes(root, **criteria)
    if index < len(matches):
        return matches[index]
    return None


def tap_point(x: int, y: int, label: str, delay: float) -> None:
    print(f"  [TAP] {label} -> ({x}, {y})")
    run_adb("shell", "input", "tap", str(x), str(y))
    time.sleep(delay)


def tap_node(
    *,
    label: str,
    delay: float = 1.5,
    index: int = 0,
    required: bool = True,
    **criteria,
) -> UiNode | None:
    root = dump_ui_xml()
    node = find_node(root, index=index, **criteria)
    if node is None:
        if required:
            raise RuntimeError(f"UI node not found for '{label}': {criteria}")
        print(f"  [SKIP] '{label}' not visible")
        return None
    cx, cy = node.center
    tap_point(cx, cy, label, delay)
    return node


def wait_for_node(
    *,
    label: str,
    timeout: float = 15.0,
    poll_interval: float = 1.0,
    **criteria,
) -> UiNode:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        root = dump_ui_xml()
        node = find_node(root, **criteria)
        if node is not None:
            return node
        time.sleep(poll_interval)
    raise RuntimeError(f"Timed out waiting for '{label}': {criteria}")


def swipe(x1: int, y1: int, x2: int, y2: int, duration_ms: int = 320, delay: float = 1.0) -> None:
    run_adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(duration_ms))
    time.sleep(delay)


def scroll_down(screen_size: tuple[int, int], delay: float = 1.0) -> None:
    w, h = screen_size
    swipe(w // 2, int(h * 0.75), w // 2, int(h * 0.28), duration_ms=350, delay=delay)


def scroll_up(screen_size: tuple[int, int], delay: float = 1.0) -> None:
    w, h = screen_size
    swipe(w // 2, int(h * 0.30), w // 2, int(h * 0.78), duration_ms=350, delay=delay)


def scroll_and_tap(
    screen_size: tuple[int, int],
    *,
    label: str,
    max_scrolls: int = 4,
    delay: float = 1.5,
    **criteria,
) -> UiNode:
    for _ in range(max_scrolls + 1):
        root = dump_ui_xml()
        node = find_node(root, **criteria)
        if node is not None:
            cx, cy = node.center
            tap_point(cx, cy, label, delay)
            return node
        scroll_down(screen_size, delay=0.8)
    raise RuntimeError(f"Node '{label}' not found after scrolling: {criteria}")


def input_text(text: str, *, ime: str = "clipboard") -> None:
    if ime == "adbkeyboard":
        run_adb("shell", "am", "broadcast", "-a", "ADB_INPUT_TEXT", "--es", "msg", text)
        time.sleep(0.5)
        return

    b64 = base64.b64encode(text.encode("utf-8")).decode("ascii")
    run_adb("shell", "am", "broadcast", "-n", CLIPBOARD_RECEIVER, "--es", "text_b64", b64)
    time.sleep(0.35)
    run_adb("shell", "input", "keyevent", "279")  # KEYCODE_PASTE
    time.sleep(0.6)


def swipe_node_left(
    screen_size: tuple[int, int],
    *,
    label: str,
    delay: float = 1.5,
    **criteria,
) -> None:
    root = dump_ui_xml()
    node = find_node(root, **criteria)
    if node is None:
        print(f"  [SKIP] Cannot swipe '{label}'; node not found")
        return
    _, cy = node.center
    w, _ = screen_size
    print(f"  [SWIPE LEFT] {label} at y={cy}")
    swipe(int(w * 0.86), cy, int(w * 0.14), cy, duration_ms=300, delay=delay)


def run_preflight() -> int:
    print("[1/4] Checking ADB connection...")
    devices_out = run_adb("devices").stdout.decode("utf-8", errors="replace").strip().splitlines()
    attached = [line for line in devices_out[1:] if line.strip() and "\tdevice" in line]
    if not attached:
        print("FAIL: No ADB device in 'device' state.")
        return 1
    print(f"  OK: {attached[0]}")

    print("[2/4] Checking screen size...")
    w, h = get_screen_size()
    print(f"  OK: {w}x{h}")

    print("[3/4] Checking uiautomator XML dump...")
    root = dump_ui_xml()
    print(f"  OK: Parsed {len(iter_nodes(root))} UI nodes")

    print("[4/4] Checking DemoClipboardReceiver broadcast...")
    b64 = base64.b64encode("양파".encode("utf-8")).decode("ascii")
    res = run_adb("shell", "am", "broadcast", "-n", CLIPBOARD_RECEIVER, "--es", "text_b64", b64)
    out = res.stdout.decode("utf-8", errors="replace").strip()
    print(f"  OK: {out}")

    print("\nPreflight passed! Ready for UI demo recording.")
    return 0


def step_launch_app(delay: float) -> None:
    print("\n=== Launch App ===")
    run_adb("shell", "am", "start", "-W", "-n", MAIN_ACTIVITY)
    time.sleep(delay)
    wait_for_node(label="Home loaded", timeout=15.0, text_contains="오늘의 추천 레시피")


def step_home(screen: tuple[int, int], delay: float) -> None:
    print("\n=== Home Tour ===")
    scroll_down(screen, delay=delay)
    scroll_up(screen, delay=delay)


def step_notifications(screen: tuple[int, int], delay: float) -> None:
    print("\n=== Notifications Tour ===")
    tap_node(label="Notification bell", delay=delay, text="🔔")
    tap_node(label="Test notification button", delay=delay, text="테스트")
    wait_for_node(label="Test notification item", timeout=8.0, text="유통기한 알림 테스트")
    tap_node(label="Mark test notification read", delay=delay, text="유통기한 알림 테스트")
    swipe_node_left(screen, label="Delete test notification", delay=delay, text="유통기한 알림 테스트")
    tap_node(label="Scheduled tab", delay=delay, text_contains="예정된 알림", required=False)
    tap_node(label="Back from notifications", delay=delay, content_desc="뒤로")


def step_ocr(delay: float) -> None:
    print("\n=== OCR Scan Tour (Camera + Manual Handoff) ===")
    tap_node(label="Add FAB", delay=delay, content_desc="추가")
    tap_node(label="Bulk OCR scan card", delay=delay, text="일괄 등록")
    tap_node(label="Take photo option", delay=delay, text="사진 찍기")
    while True:
        answer = input(
            "\n[수동 OCR] 사진 촬영 → AI 인식 확인 → 냉장고에 추가까지 완료한 뒤 Enter(또는 y)를 누르세요: "
        ).strip().lower()
        if answer in ("", "y", "yes"):
            break
        print("  계속하려면 Enter 또는 y를 입력해주세요.")
    time.sleep(delay)


def step_add(screen: tuple[int, int], delay: float, item_name: str, ime: str) -> None:
    print("\n=== Add Screen Tour ===")
    tap_node(label="Add FAB", delay=delay, content_desc="추가")
    tap_node(label="Custom emoji button", delay=delay, content_desc="이모지 변경")
    tap_node(label="Pick onion emoji", delay=delay, text="🧅")
    tap_node(label="Food name EditText", delay=0.6, class_name="android.widget.EditText")
    input_text(item_name, ime=ime)
    time.sleep(1.0)
    tap_node(
        label=f"Suggestion chip '{item_name}'",
        delay=delay,
        required=False,
        text=item_name,
        class_name="android.widget.TextView",
    )
    tap_node(label="Unit preset '개'", delay=delay, required=False, text="개")
    scroll_and_tap(screen, label="Submit add item", delay=2.5, text_contains="추가하기")


def step_fridge(delay: float, item_name: str, cleanup_demo_item: bool) -> None:
    print("\n=== Fridge Screen Tour ===")
    tap_node(label="Fridge tab", delay=delay, text="냉장고")
    tap_node(label="Star first unstarred item", delay=delay, required=False, content_desc="즐겨찾기 등록")
    tap_node(label="Pinned Favorites filter", delay=delay, text="즐겨찾기")
    tap_node(label="All filter", delay=delay, text="전체")

    root = dump_ui_xml()
    target = find_node(root, text_contains=item_name, class_name="android.widget.TextView")
    if target is not None:
        cx, cy = target.center
        tap_point(cx, cy, f"Open detail/edit sheet ({item_name})", delay)
        tap_node(label="Close detail/edit sheet", delay=delay, content_desc="닫기")

    if cleanup_demo_item:
        root = dump_ui_xml()
        item_node = find_node(root, text=item_name, class_name="android.widget.TextView")
        delete_nodes = find_nodes(root, content_desc="삭제")
        if item_node is not None and delete_nodes:
            _, target_y = item_node.center
            closest = min(delete_nodes, key=lambda n: abs(n.center[1] - target_y))
            if abs(closest.center[1] - target_y) < 180:
                dx, dy = closest.center
                tap_point(dx, dy, f"Cleanup demo item '{item_name}'", delay)


def step_stats(screen: tuple[int, int], delay: float) -> None:
    print("\n=== Stats Screen Tour ===")
    tap_node(label="Stats tab", delay=delay, text="통계")
    tap_node(label="Expand '이번 주' bucket", delay=delay, required=False, text="이번 주")
    scroll_down(screen, delay=delay)
    scroll_up(screen, delay=1.0)


def step_cleanout(screen: tuple[int, int], delay: float) -> None:
    print("\n=== CleanOut Screen Tour ===")
    tap_node(label="CleanOut tab", delay=delay, text="냉털")
    tap_node(label="Open ingredient picker sheet", delay=delay, text="재료 고르기")
    tap_node(label="Sheet Favorites filter", delay=delay, required=False, text_contains="⭐ 즐겨찾기")
    tap_node(label="Sheet All filter", delay=delay, required=False, text_contains="전체 (")
    tap_node(label="Confirm picker selection", delay=delay, text_contains="선택 완료")
    tap_node(label="Request recommendations", delay=1.0, text="레시피 추천 받기")

    wait_for_node(label="Recipe recommendation result", timeout=15.0, text_contains="자세히 보기")
    tap_node(label="Open recipe detail", delay=2.2, text_contains="자세히 보기")
    scroll_down(screen, delay=delay)
    tap_node(label="Back from recipe detail", delay=delay, content_desc="뒤로")
    tap_node(label="Return to Home", delay=delay, text="홈")


def main() -> int:
    parser = argparse.ArgumentParser(description="CleanOutFridge UIAutomator demo tour")
    parser.add_argument(
        "--preflight",
        action="store_true",
        help="Verify ADB, wm size, uiautomator dump, and Korean clipboard receiver without running the demo.",
    )
    parser.add_argument(
        "--scenario",
        choices=["full", "home", "notifications", "ocr", "add", "fridge", "stats", "cleanout"],
        default="full",
        help="Which demo scenario to run (default: full).",
    )
    parser.add_argument("--countdown", type=int, default=5, help="Seconds before starting UI interactions.")
    parser.add_argument("--delay", type=float, default=1.5, help="Pause in seconds after each tap.")
    parser.add_argument("--item-name", default="양파", help="Korean ingredient name used in the Add demo.")
    parser.add_argument(
        "--skip-ocr",
        action="store_true",
        help="Skip the manual camera OCR step during the 'full' scenario.",
    )
    parser.add_argument(
        "--ime",
        choices=["clipboard", "adbkeyboard"],
        default="clipboard",
        help="Method used to inject Korean text (default: clipboard via DemoClipboardReceiver).",
    )
    parser.add_argument(
        "--cleanup-demo-item",
        action="store_true",
        help="Delete the added demo item during the Fridge step.",
    )
    args = parser.parse_args()

    if args.preflight:
        return run_preflight()

    screen = get_screen_size()
    if args.countdown > 0:
        print(f"Starting '{args.scenario}' scenario in {args.countdown}s (start Android screen recorder now)...")
        for sec in range(args.countdown, 0, -1):
            print(f"  {sec}...")
            time.sleep(1)

    step_launch_app(args.delay)
    if args.scenario in ("full", "home"):
        step_home(screen, args.delay)
    if args.scenario in ("full", "notifications"):
        step_notifications(screen, args.delay)
    if args.scenario == "ocr" or (args.scenario == "full" and not args.skip_ocr):
        step_ocr(args.delay)
    if args.scenario in ("full", "add"):
        step_add(screen, args.delay, args.item_name, args.ime)
    if args.scenario in ("full", "fridge"):
        step_fridge(args.delay, args.item_name, args.cleanup_demo_item)
    if args.scenario in ("full", "stats"):
        step_stats(screen, args.delay)
    if args.scenario in ("full", "cleanout"):
        step_cleanout(screen, args.delay)

    print("\nUI demo tour completed!")
    return 0


if __name__ == "__main__":
    sys.exit(main())
