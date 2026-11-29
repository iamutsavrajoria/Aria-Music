#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Attack-surface guard for every manifest that can reach the merged app manifest (stress-test S6).

Usage: check_manifest_surface.py [repo-root]

Scans app/src/main/AndroidManifest.xml (required), every other <module>/src/main/AndroidManifest.xml and
app/src/gms/AndroidManifest.xml. Fails when any of them:
  - declares an android:exported="true" component other than MainActivity (app module) or AriaPlaybackService;
  - has an <intent-filter> on anything but MainActivity (exactly MAIN + LAUNCHER) or AriaPlaybackService
    (exactly the androidx.media3.session.MediaSessionService action, no category, no data);
  - requests a permission other than INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, FOREGROUND_SERVICE
    and FOREGROUND_SERVICE_MEDIA_PLAYBACK;
  - sets usesCleartextTraffic to anything but "false" (the app manifest must set it explicitly);
  - in the app manifest, sets allowBackup to anything but "true" (backup content is limited by the exclusion rules,
    see check-backup-rules.sh).
It also fails when navDeepLink or deepLinks appears in any module's src/main sources (deep links would add exported entry points).
Only main and gms manifests are read, so debug-only manifests merged in by test builds are not affected.
"""
import sys
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = "{http://schemas.android.com/apk/res/android}"
MAIN_ACTIVITY = ".MainActivity"
PLAYBACK_SERVICE = "app.aria.playback.AriaPlaybackService"
MEDIA_SESSION_ACTION = {"androidx.media3.session.MediaSessionService"}
ALLOWED_PERMISSIONS = {
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
}
COMPONENTS = ("activity", "activity-alias", "service", "receiver", "provider")
LAUNCHER = ({"android.intent.action.MAIN"}, {"android.intent.category.LAUNCHER"})
APP_MAIN = "app/src/main/AndroidManifest.xml"


def is_main_activity(tag: str, name: str | None) -> bool:
    return tag == "activity" and name in (MAIN_ACTIVITY, "app.aria.music.MainActivity")


def is_playback_service(tag: str, name: str | None) -> bool:
    return tag == "service" and name == PLAYBACK_SERVICE


def filter_parts(f: ET.Element):
    actions = {a.get(ANDROID + "name") for a in f.findall("action")}
    cats = {c.get(ANDROID + "name") for c in f.findall("category")}
    return actions, cats, f.findall("data")


def manifest_files(root: Path) -> list[Path]:
    files = {root / APP_MAIN, root / "app/src/gms/AndroidManifest.xml"}
    files.update(root.glob("*/src/main/AndroidManifest.xml"))
    return sorted(f for f in files if f == root / APP_MAIN or f.is_file())


def manifest_problems(root: Path, manifest: Path) -> list[str]:
    rel = manifest.relative_to(root)
    out: list[str] = []
    try:
        tree = ET.parse(manifest).getroot()
    except (OSError, ET.ParseError) as e:
        return [f"cannot read {rel}: {e}"]
    is_app = str(rel) == APP_MAIN
    for el in tree.iter():
        if el.tag.startswith("uses-permission"):
            name = el.get(ANDROID + "name")
            if name not in ALLOWED_PERMISSIONS:
                out.append(f"{rel}: permission not allowed: {name}")
        elif el.tag in ("permission", "permission-group", "permission-tree"):
            out.append(f"{rel}: declaring a permission is not allowed: <{el.tag}> {el.get(ANDROID + 'name')}")
    app = tree.find("application")
    if app is None:
        return out + ([f"{rel}: manifest has no <application>"] if is_app else [])
    cleartext = app.get(ANDROID + "usesCleartextTraffic")
    if cleartext != "false" and (is_app or cleartext is not None):
        out.append(f'{rel}: usesCleartextTraffic must be "false"')
    if is_app and app.get(ANDROID + "allowBackup") != "true":
        out.append(f'{rel}: allowBackup must stay "true" (backup rules do the excluding); changing it needs a decision')
    for tag in COMPONENTS:
        for c in app.iter(tag):
            name = c.get(ANDROID + "name")
            main = is_app and is_main_activity(tag, name)
            service = is_playback_service(tag, name)
            allowed = main or service
            if c.get(ANDROID + "exported") == "true" and not allowed:
                out.append(f"{rel}: exported component not on the allow-list: <{tag}> {name}")
            filters = c.findall("intent-filter")
            if filters and not allowed:
                out.append(f"{rel}: intent-filter on a component not on the allow-list: <{tag}> {name}")
            for f in filters if allowed else []:
                actions, cats, data = filter_parts(f)
                if main and ((actions, cats) != LAUNCHER or data):
                    out.append(f"{rel}: MainActivity intent-filter must be exactly MAIN + LAUNCHER, found actions={sorted(map(str, actions))} categories={sorted(map(str, cats))} data={len(data)}")
                if service and (actions != MEDIA_SESSION_ACTION or cats or data):
                    out.append(f"{rel}: AriaPlaybackService intent-filter must be exactly the MediaSessionService action, found actions={sorted(map(str, actions))} categories={sorted(map(str, cats))} data={len(data)}")
            if service and c.get(ANDROID + "exported") != "true":
                out.append(f"{rel}: AriaPlaybackService must stay exported (Media3 controllers bind to it)")
    return out


def problems(root: Path) -> list[str]:
    out: list[str] = []
    for manifest in manifest_files(root):
        out += manifest_problems(root, manifest)
    for src in sorted(root.glob("*/src/main")):
        for f in sorted(p for p in src.rglob("*") if p.suffix in (".kt", ".java")):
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
