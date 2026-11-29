# SPDX-License-Identifier: GPL-3.0-only
import pathlib, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "scripts" / "check_manifest_surface.py"
REAL = ROOT / "app" / "src" / "main" / "AndroidManifest.xml"

TEMPLATE = """<manifest xmlns:android="http://schemas.android.com/apk/res/android">
{perms}
    <application android:name=".AriaApp" android:allowBackup="{backup}" android:usesCleartextTraffic="{clear}">
        <activity android:name=".MainActivity" android:exported="true">
            {main_filter}
        </activity>
        {extra}
    </application>
</manifest>
"""
LAUNCHER = '<intent-filter><action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>'
PERMS = "\n".join(f'<uses-permission android:name="android.permission.{p}" />' for p in ("INTERNET", "ACCESS_NETWORK_STATE", "POST_NOTIFICATIONS"))


def make(tmp, perms=PERMS, backup="true", clear="false", main_filter=LAUNCHER, extra="", kotlin=None):
    m = tmp / "app/src/main/AndroidManifest.xml"
    m.parent.mkdir(parents=True, exist_ok=True)
    m.write_text(TEMPLATE.format(perms=perms, backup=backup, clear=clear, main_filter=main_filter, extra=extra))
    if kotlin is not None:
        k = tmp / "app/src/main/kotlin/app/aria/music/Nav.kt"
        k.parent.mkdir(parents=True, exist_ok=True)
        k.write_text(kotlin)
    return tmp


def run(root):
    p = subprocess.run([sys.executable, str(SCRIPT), str(root)], capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def test_real_manifest_passes():
    code, out = run(ROOT)
    assert code == 0, out


def test_real_manifest_exists():
    assert REAL.is_file()


def test_good_sample_passes(tmp_path):
    code, out = run(make(tmp_path, kotlin="fun x() {}"))
    assert code == 0, out


def test_extra_exported_activity_fails(tmp_path):
    code, out = run(make(tmp_path, extra='<activity android:name=".Other" android:exported="true" />'))
    assert code == 1 and "Other" in out, out


def test_exported_service_receiver_provider_fail(tmp_path):
    for tag in ("service", "receiver", "provider"):
        code, out = run(make(tmp_path, extra=f'<{tag} android:name=".X" android:exported="true" />'))
        assert code == 1 and "exported component" in out, (tag, out)


def test_unexported_component_is_fine(tmp_path):
    code, out = run(make(tmp_path, extra='<service android:name=".S" android:exported="false" />'))
    assert code == 0, out


def test_intent_filter_on_other_component_fails(tmp_path):
    extra = '<receiver android:name=".R" android:exported="false"><intent-filter><action android:name="x.Y" /></intent-filter></receiver>'
    code, out = run(make(tmp_path, extra=extra))
    assert code == 1 and "intent-filter" in out, out


def test_extra_intent_filter_on_main_fails(tmp_path):
    view = '<intent-filter><action android:name="android.intent.action.VIEW" /><category android:name="android.intent.category.DEFAULT" /><data android:scheme="https" /></intent-filter>'
    code, out = run(make(tmp_path, main_filter=LAUNCHER + view))
    assert code == 1 and "MainActivity intent-filter" in out, out


def test_extra_action_in_launcher_filter_fails(tmp_path):
    f = '<intent-filter><action android:name="android.intent.action.MAIN" /><action android:name="android.intent.action.SEND" /><category android:name="android.intent.category.LAUNCHER" /></intent-filter>'
    code, out = run(make(tmp_path, main_filter=f))
    assert code == 1, out


def test_extra_permission_fails(tmp_path):
    code, out = run(make(tmp_path, perms=PERMS + '<uses-permission android:name="android.permission.READ_CONTACTS" />'))
    assert code == 1 and "READ_CONTACTS" in out, out


def test_sdk_scoped_permission_fails(tmp_path):
    code, out = run(make(tmp_path, perms=PERMS + '<uses-permission-sdk-23 android:name="android.permission.CAMERA" />'))
    assert code == 1 and "CAMERA" in out, out


def test_cleartext_true_fails(tmp_path):
    code, out = run(make(tmp_path, clear="true"))
    assert code == 1 and "usesCleartextTraffic" in out, out


def test_allow_backup_change_fails(tmp_path):
    code, out = run(make(tmp_path, backup="false"))
    assert code == 1 and "allowBackup" in out, out


def test_nav_deep_link_fails(tmp_path):
    code, out = run(make(tmp_path, kotlin="composable<X>(deepLinks = listOf(navDeepLink<X>(basePath = \"a\")))"))
    assert code == 1 and "navDeepLink" in out, out


def test_missing_manifest_fails(tmp_path):
    code, out = run(tmp_path)
    assert code == 1, out


PERM_NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
SERVICE = (
    '<service android:name="app.aria.playback.AriaPlaybackService" android:exported="true" android:foregroundServiceType="mediaPlayback">'
    '<intent-filter><action android:name="androidx.media3.session.MediaSessionService" /></intent-filter></service>'
)


def module(tmp, path, body, application=True):
    m = tmp / path
    m.parent.mkdir(parents=True, exist_ok=True)
    inner = f"<application>{body}</application>" if application else body
    m.write_text(f"<manifest {PERM_NS}>{inner}</manifest>")


def base(tmp):
    return make(tmp, kotlin="fun x() {}")


def test_playback_service_allow_listed_passes(tmp_path):
    base(tmp_path)
    fg = '<uses-permission android:name="android.permission.FOREGROUND_SERVICE" /><uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />'
    module(tmp_path, "playback/src/main/AndroidManifest.xml", fg + "<application>" + SERVICE + "</application>", application=False)
    code, out = run(tmp_path)
    assert code == 0, out


def test_other_module_exported_component_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "playback/src/main/AndroidManifest.xml", '<service android:name=".Evil" android:exported="true" />')
    code, out = run(tmp_path)
    assert code == 1 and "playback/src/main" in out and "Evil" in out, out


def test_other_module_intent_filter_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "innertube/src/main/AndroidManifest.xml", '<receiver android:name=".R" android:exported="false"><intent-filter><action android:name="x.Y" /></intent-filter></receiver>')
    code, out = run(tmp_path)
    assert code == 1 and "intent-filter" in out, out


def test_other_module_permission_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "innertube/src/main/AndroidManifest.xml", '<uses-permission android:name="android.permission.RECORD_AUDIO" />', application=False)
    code, out = run(tmp_path)
    assert code == 1 and "RECORD_AUDIO" in out, out


def test_gms_manifest_exported_component_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "app/src/gms/AndroidManifest.xml", '<activity android:name=".CastOptions" android:exported="true" />')
    code, out = run(tmp_path)
    assert code == 1 and "app/src/gms" in out, out


def test_gms_manifest_permission_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "app/src/gms/AndroidManifest.xml", '<uses-permission android:name="android.permission.CAMERA" />', application=False)
    code, out = run(tmp_path)
    assert code == 1 and "CAMERA" in out, out


def test_playback_service_extra_action_fails(tmp_path):
    base(tmp_path)
    svc = SERVICE.replace("</intent-filter>", '<action android:name="android.intent.action.VIEW" /></intent-filter>')
    module(tmp_path, "playback/src/main/AndroidManifest.xml", svc)
    code, out = run(tmp_path)
    assert code == 1 and "AriaPlaybackService intent-filter" in out, out


def test_playback_service_category_or_data_fails(tmp_path):
    base(tmp_path)
    svc = SERVICE.replace("</intent-filter>", '<category android:name="android.intent.category.DEFAULT" /><data android:scheme="https" /></intent-filter>')
    module(tmp_path, "playback/src/main/AndroidManifest.xml", svc)
    code, out = run(tmp_path)
    assert code == 1 and "AriaPlaybackService intent-filter" in out, out


def test_playback_service_wrong_action_fails(tmp_path):
    base(tmp_path)
    svc = SERVICE.replace("androidx.media3.session.MediaSessionService", "android.media.browse.MediaBrowserService")
    module(tmp_path, "playback/src/main/AndroidManifest.xml", svc)
    code, out = run(tmp_path)
    assert code == 1, out


def test_service_name_lookalike_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "playback/src/main/AndroidManifest.xml", SERVICE.replace("AriaPlaybackService", "OtherService"))
    code, out = run(tmp_path)
    assert code == 1 and "OtherService" in out, out


def test_declared_permission_fails(tmp_path):
    base(tmp_path)
    module(tmp_path, "playback/src/main/AndroidManifest.xml", '<permission android:name="app.aria.X" />', application=False)
    code, out = run(tmp_path)
    assert code == 1 and "declaring a permission" in out, out


def test_other_module_cleartext_fails(tmp_path):
    base(tmp_path)
    m = tmp_path / "innertube/src/main/AndroidManifest.xml"
    m.parent.mkdir(parents=True)
    m.write_text(f'<manifest {PERM_NS}><application android:usesCleartextTraffic="true" /></manifest>')
    code, out = run(tmp_path)
    assert code == 1 and "usesCleartextTraffic" in out, out


def test_nav_deep_link_in_other_module_fails(tmp_path):
    base(tmp_path)
    k = tmp_path / "playback/src/main/kotlin/A.kt"
    k.parent.mkdir(parents=True)
    k.write_text("val x = navDeepLink<X>()")
    code, out = run(tmp_path)
    assert code == 1 and "navDeepLink" in out, out
