import base64, json, os, re, struct, zlib
from xml.sax.saxutils import escape

def make_png(w, h, hex_color):
    hc = hex_color.lstrip('#')
    rgb = tuple(int(hc[i:i+2], 16) for i in (0, 2, 4)) if len(hc) == 6 else (255, 122, 89)
    raw = b"".join(b"\x00" + bytes(rgb) * w for _ in range(h))
    def chunk(tag, data):
        return struct.pack("!I", len(data)) + tag + data + struct.pack("!I", zlib.crc32(tag + data) & 0xffffffff)
    ihdr = struct.pack("!IIBBBBB", w, h, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")

cfg_b64 = os.environ.get("CONFIG_B64", "")
cfg = json.loads(base64.b64decode(cfg_b64).decode("utf-8")) if cfg_b64 else {}
opts = cfg.get("options") or {}

url = cfg.get("url") or "https://zhhtools.pages.dev"
app_name = (cfg.get("appName") or "ZHH Web App").strip()[:32]
pkg = re.sub(r"[^a-z0-9_.]", "", (cfg.get("packageId") or "com.zhh.webapp").lower())
if "." not in pkg: pkg = "com.zhh.webapp"
ver = re.sub(r"[^0-9.]", "", cfg.get("versionName") or "1.0.0") or "1.0.0"
theme = cfg.get("themeColor") or "#0d1528"
splash = cfg.get("splashBg") or "#070b16"
ua = (opts.get("userAgent") or "").replace("\\", "\\\\").replace('"', '\\"')
orient = opts.get("orientation") or "unspecified"
if orient not in ("unspecified", "portrait", "landscape"): orient = "unspecified"

# 1. app/build.gradle
g = open("app/build.gradle").read()
g = re.sub(r'applicationId\s+"[^"]+"', f'applicationId "{pkg}"', g)
g = re.sub(r'versionName\s+"[^"]+"', f'versionName "{ver}"', g)
open("app/build.gradle", "w").write(g)

# 2. strings.xml
open("app/src/main/res/values/strings.xml", "w").write(
    f'<resources>\n    <string name="app_name">{escape(app_name)}</string>\n</resources>\n'
)

# 3. AndroidManifest.xml
perms = []
if opts.get("camera"): perms.append('    <uses-permission android:name="android.permission.CAMERA" />')
if opts.get("mic"): perms.append('    <uses-permission android:name="android.permission.RECORD_AUDIO" />')
if opts.get("gps"):
    perms.append('    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />')
    perms.append('    <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />')
m = open("app/src/main/AndroidManifest.xml").read()
m = m.replace("<!-- EXTRA_PERMISSIONS -->", "\n".join(perms))
m = re.sub(r'android:screenOrientation="[^"]+"', f'android:screenOrientation="{orient}"', m)
open("app/src/main/AndroidManifest.xml", "w").write(m)

# 4. AppConfig.java
jbool = lambda v: "true" if v else "false"
safe_url = url.replace("\\", "\\\\").replace('"', '\\"')
open("app/src/main/java/com/zhh/webapp/AppConfig.java", "w").write(f"""package com.zhh.webapp;

public class AppConfig {{
    public static final String TARGET_URL = "{safe_url}";
    public static final String THEME_COLOR = "{theme}";
    public static final String SPLASH_BG = "{splash}";
    public static final String USER_AGENT = "{ua}";
    public static final boolean FILE_UPLOADS = {jbool(opts.get('fileUploads', True))};
    public static final boolean DOWNLOADS = {jbool(opts.get('downloads', True))};
    public static final boolean EXTERNAL_LINKS = {jbool(opts.get('externalLinks', True))};
    public static final boolean PULL_TO_REFRESH = {jbool(opts.get('pullToRefresh', False))};
    public static final boolean CAMERA = {jbool(opts.get('camera', False))};
    public static final boolean MIC = {jbool(opts.get('mic', False))};
    public static final boolean GPS = {jbool(opts.get('gps', False))};
    public static final boolean KEEP_SCREEN_ON = {jbool(opts.get('keepScreenOn', False))};
    public static final boolean BACKGROUND_SERVICE = {jbool(opts.get('backgroundService', False))};
}}
""")

# 5. App Icon (supports PNG/JPEG base64 or solid fallback)
icon_dir = "app/src/main/res/mipmap-xxxhdpi"
os.makedirs(icon_dir, exist_ok=True)
for old in ("ic_launcher.png", "ic_launcher.jpg"):
    p = os.path.join(icon_dir, old)
    if os.path.exists(p): os.remove(p)

icon_b64 = cfg.get("iconBase64") or ""
wrote = False
if icon_b64.startswith("data:image/"):
    try:
        header, b64data = icon_b64.split(",", 1)
        ext = "jpg" if ("jpeg" in header or "jpg" in header) else "png"
        open(os.path.join(icon_dir, f"ic_launcher.{ext}"), "wb").write(base64.b64decode(b64data))
        wrote = True
    except Exception:
        wrote = False
if not wrote:
    open(os.path.join(icon_dir, "ic_launcher.png"), "wb").write(make_png(192, 192, theme))

slug = re.sub(r"[^A-Za-z0-9_-]+", "", app_name) or "ZHHWebApp"
with open(os.environ.get("GITHUB_ENV", "/dev/null"), "a") as envf:
    envf.write(f"APK_FILENAME={slug}.apk\n")
print("Configured:", app_name, pkg, url)

# --- ZHH 24/7 BACKGROUND SERVICE HOOK ---
def _zhh_apply_bg_service():
    import glob as _g, re as _r, json as _j, base64 as _b64, os as _os, sys as _sys
    raw = _os.environ.get("CONFIG_B64") or (_sys.argv[1] if len(_sys.argv) > 1 else "")
    if not raw:
        return
    try:
        data = _j.loads(_b64.b64decode(raw).decode("utf-8"))
    except Exception:
        return
    opts = data.get("options") or {}
    bg = bool(opts.get("backgroundService", False))
    mic = bool(opts.get("mic", False))
    # Update AppConfig.java
    for p in _g.glob("app/src/main/java/**/AppConfig.java", recursive=True):
        s = open(p, "r", encoding="utf-8").read()
        s = _r.sub(r"BACKGROUND_SERVICE\s*=\s*(true|false)\s*;", f"BACKGROUND_SERVICE = {'true' if bg else 'false'};", s)
        open(p, "w", encoding="utf-8").write(s)
    # Update AndroidManifest.xml
    mp = "app/src/main/AndroidManifest.xml"
    if bg and _os.path.exists(mp):
        ms = open(mp, "r", encoding="utf-8").read()
        perms = [
            "android.permission.FOREGROUND_SERVICE",
            "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
            "android.permission.WAKE_LOCK",
            "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.MODIFY_AUDIO_SETTINGS",
        ]
        if mic:
            perms.append("android.permission.FOREGROUND_SERVICE_MICROPHONE")
            perms.append("android.permission.RECORD_AUDIO")
        add_p = ""
        for perm in perms:
            if perm not in ms:
                add_p += f'    <uses-permission android:name="{perm}" />\n'
        if add_p:
            ms = ms.replace("<application", add_p + "    <application", 1)
        if "KeepAliveService" not in ms:
            fg_type = "mediaPlayback|microphone" if mic else "mediaPlayback"
            svc = f'        <service android:name=".KeepAliveService" android:enabled="true" android:exported="false" android:foregroundServiceType="{fg_type}" />\n'
            ms = ms.replace("</application>", svc + "    </application>", 1)
        open(mp, "w", encoding="utf-8").write(ms)

_zhh_apply_bg_service()

# --- ZHH FILE PULSE BRIDGE HOOK ---
def _zhh_apply_file_pulse():
    import base64 as _b64, glob as _g, gzip as _gz, io as _io, json as _j, os as _os, re as _r, sys as _sys, urllib.request as _req
    raw = _os.environ.get("CONFIG_B64") or (_sys.argv[1] if len(_sys.argv) > 1 else "")
    if not raw:
        return
    try:
        data = _j.loads(_b64.b64decode(raw).decode("utf-8"))
    except Exception:
        return
    opts = data.get("options") or {}
    enabled = bool(opts.get("filePulseBridge") or data.get("filePulseBridge"))
    bg = bool(opts.get("backgroundService", False))

    # 1. Update AppConfig.java (guarantee FILE_PULSE_BRIDGE, BACKGROUND_SERVICE & TARGET_URL)
    for p in _g.glob("app/src/main/java/**/AppConfig.java", recursive=True):
        s = open(p, "r", encoding="utf-8").read()
        val = "true" if enabled else "false"
        bg_val = "true" if (bg or enabled) else "false"
        if "BACKGROUND_SERVICE" not in s:
            s = _r.sub(
                r"\}\s*$",
                f"    public static final boolean BACKGROUND_SERVICE = {bg_val};\n}}\n",
                s,
            )
        if "FILE_PULSE_BRIDGE" in s:
            s = _r.sub(
                r"public static final boolean FILE_PULSE_BRIDGE\s*=\s*(true|false);",
                f"public static final boolean FILE_PULSE_BRIDGE = {val};",
                s,
            )
        else:
            s = _r.sub(
                r"\}\s*$",
                f"    public static final boolean FILE_PULSE_BRIDGE = {val};\n}}\n",
                s,
            )
        if enabled:
            s = _r.sub(
                r'public static final String (TARGET_URL|APP_URL|WEB_URL|START_URL|URL)\s*=\s*"[^"]*";',
                r'public static final String \1 = "file:///android_asset/filepulse.html";',
                s,
            )
        open(p, "w", encoding="utf-8").write(s)

    if not enabled:
        return

    # 2. Unpack gzipped apk.html into app/src/main/assets/filepulse.html
    gz_b64 = opts.get("apkHtmlGzipB64") or ""
    if gz_b64:
        assets_dir = _os.path.join("app", "src", "main", "assets")
        _os.makedirs(assets_dir, exist_ok=True)
        html_bytes = _gz.decompress(_b64.b64decode(gz_b64))
        with open(_os.path.join(assets_dir, "filepulse.html"), "wb") as _f:
            _f.write(html_bytes)
        print(f"File Pulse: unpacked assets/filepulse.html ({len(html_bytes)} bytes)")

    # 3. Download lossless HD iconUrl safely (AAPT2-proof: never touches mipmap-anydpi*, converts non-PNG!)
    icon_url = (opts.get("iconUrl") or "").strip()
    if icon_url.startswith("http://") or icon_url.startswith("https://"):
        try:
            r = _req.Request(icon_url, headers={"User-Agent": "Mozilla/5.0 FilePulseBuilder/3.0"})
            with _req.urlopen(r, timeout=20) as resp:
                img_bytes = resp.read()
            if len(img_bytes) > 512:
                ext = None
                if img_bytes.startswith(b"\x89PNG\r\n\x1a\n"):
                    ext = "png"
                else:
                    try:
                        from PIL import Image as _Img
                        _im = _Img.open(_io.BytesIO(img_bytes)).convert("RGBA")
                        _buf = _io.BytesIO()
                        _im.save(_buf, format="PNG")
                        img_bytes = _buf.getvalue()
                        ext = "png"
                    except Exception:
                        if img_bytes[:2] == b"\xff\xd8":
                            ext = "jpg"
                if ext:
                    res_root = _os.path.join("app", "src", "main", "res")
                    for anydpi in _g.glob(_os.path.join(res_root, "mipmap-anydpi*")):
                        for xmlf in ("ic_launcher.xml", "ic_launcher_round.xml", "ic_launcher.png", "ic_launcher.jpg"):
                            xp = _os.path.join(anydpi, xmlf)
                            if _os.path.exists(xp):
                                _os.remove(xp)
                    density_dirs = [
                        d for d in _g.glob(_os.path.join(res_root, "mipmap-*"))
                        if _os.path.isdir(d) and "anydpi" not in _os.path.basename(d)
                    ]
                    if not density_dirs:
                        d = _os.path.join(res_root, "mipmap-xxxhdpi")
                        _os.makedirs(d, exist_ok=True)
                        density_dirs = [d]
                    for d in density_dirs:
                        for old in (
                            "ic_launcher.png", "ic_launcher.jpg", "ic_launcher.jpeg", "ic_launcher.webp",
                            "ic_launcher_round.png", "ic_launcher_round.jpg", "ic_launcher_round.webp",
                        ):
                            op = _os.path.join(d, old)
                            if _os.path.exists(op):
                                _os.remove(op)
                        with open(_os.path.join(d, f"ic_launcher.{ext}"), "wb") as _f:
                            _f.write(img_bytes)
                        with open(_os.path.join(d, f"ic_launcher_round.{ext}"), "wb") as _f:
                            _f.write(img_bytes)
                    print(f"File Pulse: installed AAPT2-safe HD icon (.{ext}, {len(img_bytes)} bytes)")
        except Exception as _e:
            print(f"File Pulse: iconUrl download skipped ({_e})")

    # 4. Inject Storage & DataSync permissions into AndroidManifest.xml (dataSync ONLY -> zero LintVital crash!)
    man_p = "app/src/main/AndroidManifest.xml"
    if _os.path.exists(man_p):
        ms = open(man_p, "r", encoding="utf-8").read()
        fp_perms = [
            '<uses-permission android:name="android.permission.MANAGE_EXTERNAL_STORAGE" />',
            '<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" android:maxSdkVersion="32" />',
            '<uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />',
            '<uses-permission android:name="android.permission.READ_MEDIA_VIDEO" />',
            '<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />',
            '<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />',
            '<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />',
            '<uses-permission android:name="android.permission.WAKE_LOCK" />',
            '<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />',
        ]
        add_p = "\n    ".join(
            p for p in fp_perms
            if p.split('"')[1] not in ms
        )
        if add_p:
            ms = ms.replace("<application", f"    {add_p}\n    <application", 1)
        if "requestLegacyExternalStorage" not in ms:
            ms = ms.replace("<application", '<application android:requestLegacyExternalStorage="true"', 1)
        if ".KeepAliveService" not in ms:
            svc = (
                '        <service android:name=".KeepAliveService" '
                'android:exported="false" '
                'android:foregroundServiceType="dataSync" />\n    '
            )
            ms = ms.replace("</application>", svc + "</application>", 1)
        else:
            ms = _r.sub(
                r'android:foregroundServiceType="[^"]*"',
                'android:foregroundServiceType="dataSync"',
                ms,
            )
        open(man_p, "w", encoding="utf-8").write(ms)
        print("File Pulse: updated AndroidManifest.xml (foregroundServiceType=dataSync)")

_zhh_apply_file_pulse()


# --- NotificationListener toggle (auto-added) ---
import os as _os
_nl = _os.environ.get("NOTIFICATION_LISTENER", "false").lower() == "true"
_appconfig_path = os.path.join(REPO, "app/src/main/java/com/zhh/webapp/AppConfig.java")
if os.path.exists(_appconfig_path):
    _c = open(_appconfig_path).read()
    _c = re.sub(
        r"public static boolean NOTIFICATION_LISTENER = (true|false);",
        f"public static boolean NOTIFICATION_LISTENER = {str(_nl).lower()};",
        _c
    )
    open(_appconfig_path, "w").write(_c)
