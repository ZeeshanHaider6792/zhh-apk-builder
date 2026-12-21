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
