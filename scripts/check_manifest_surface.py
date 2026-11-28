#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Attack-surface guard for the app manifest (stress-test S6).

Usage: check_manifest_surface.py [repo-root]

Fails when app/src/main/AndroidManifest.xml:
  - declares an android:exported="true" component other than MainActivity;
  - has an <intent-filter> on anything but MainActivity, or one on MainActivity that is not exactly MAIN + LAUNCHER;
  - requests a permission other than INTERNET, ACCESS_NETWORK_STATE and POST_NOTIFICATIONS;
  - sets usesCleartextTraffic to anything but "false";
  - sets allowBackup to anything but "true" (backup content is limited by the exclusion rules, see check-backup-rules.sh).
It also fails when navDeepLink or deepLinks appears under app/src/main/kotlin (deep links would add exported entry points).
Only the main manifest is read, so the debug-only ui-test-manifest merged in by Compose test builds is not affected.
"""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
MAIN_ACTIVITY = ".MainActivity"
ALLOWED_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.POST_NOTIFICATIONS",
}
COMPONENTS = ("activity", "activity-alias", "service", "receiver", "provider")
LAUNCHER = ({"android.intent.action.MAIN"}, {"android.intent.category.LAUNCHER"})


def is_main_activity(name: str | None) -> bool:
    return name in (MAIN_ACTIVITY, "app.aria.music.MainActivity")


def filter_parts(f: ET.Element):
    actions = {a.get(ANDROID + "name") for a in f.findall("action")}
    cats = {c.get(ANDROID + "name") for c in f.findall("category")}
    return actions, cats, f.findall("data")


def problems(root: Path) -> list[str]:
    out: list[str] = []
    manifest = root / "app/src/main/AndroidManifest.xml"
    try:
        tree = ET.parse(manifest).getroot()
    except (OSError, ET.ParseError) as e:
        return [f"cannot read {manifest}: {e}"]
    for el in tree:
        if el.tag.startswith("uses-permission"):
            name = el.get(ANDROID + "name")
            if name not in ALLOWED_PERMISSIONS:
                out.append(f"permission not allowed: {name}")
    app = tree.find("application")
    if app is None:
        return out + ["manifest has no <application>"]
    if app.get(ANDROID + "usesCleartextTraffic") != "false":
        out.append('usesCleartextTraffic must be "false"')
    if app.get(ANDROID + "allowBackup") != "true":
        out.append('allowBackup must stay "true" (backup rules do the excluding); changing it needs a decision')
    for tag in COMPONENTS:
        for c in app.iter(tag):
            name = c.get(ANDROID + "name")
            main = tag == "activity" and is_main_activity(name)
            if c.get(ANDROID + "exported") == "true" and not main:
                out.append(f"exported component other than MainActivity: <{tag}> {name}")
            filters = c.findall("intent-filter")
            if filters and not main:
                out.append(f"intent-filter on a component other than MainActivity: <{tag}> {name}")
            if main:
                for f in filters:
                    actions, cats, data = filter_parts(f)
                    if (actions, cats) != LAUNCHER or data:
                        out.append(f"MainActivity intent-filter must be exactly MAIN + LAUNCHER, found actions={sorted(map(str, actions))} categories={sorted(map(str, cats))} data={len(data)}")
    src = root / "app/src/main/kotlin"
    if src.is_dir():
        for f in sorted(src.rglob("*.kt")):
            text = f.read_text(errors="replace")
            for word in ("navDeepLink", "deepLinks"):
                if word in text:
                    out.append(f"{word} found in {f.relative_to(root)} (deep links are not allowed)")
    return out


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    found = problems(root)
    for p in found:
        print("FAIL:", p)
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
