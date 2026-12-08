"""One description of the Islet logo, written out as Android vector drawables and as PNGs.
Run from android/:  python3 art/make_logo.py app/src/main/res art   (needs pillow and numpy)
All numbers are on a 108 x 108 grid (the size of an Android adaptive icon)."""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw

OUT_RES = sys.argv[1]            # e.g. app/src/main/res
OUT_ART = sys.argv[2]            # e.g. art

# ---------- colours
MIDNIGHT = "#0A0A0C"
GLOW = "#33279A"                  # violet glow behind the pill (PixelPlay)
PILL_A, PILL_B = "#86CBFF", "#6A5CFF"   # PixelPlay's blue -> violet
DISC = "#F4F8FF"
NOTE = "#1B2670"                  # PixelPlay's navy note
BARS = "#FFFFFF"

# ---------- geometry
PILL = dict(x0=21, y0=36, x1=87, y1=72)      # 66 x 36, fully round ends: the island
R = (PILL["y1"] - PILL["y0"]) / 2
CY = (PILL["y0"] + PILL["y1"]) / 2           # 54
DISC_C, DISC_R = (39.0, 54.0), 12.0
BAR_X = [58.3, 65.0, 71.7, 78.4]
BAR_HALF = [5.0, 9.0, 6.0, 3.0]              # half heights
BAR_W = 3.2
NDX, NDY = -0.6, 0.6                         # moves the note into the middle of the disc

def n(v): return f"{v:.2f}".rstrip("0").rstrip(".")

# the music note, as points we can use for both outputs
HEAD_C, HEAD_RX, HEAD_RY, HEAD_ROT = (36.7 + NDX, 58.0 + NDY), 3.5, 2.7, -25.0
def head_points():
    c, rx, ry, rot = HEAD_C, HEAD_RX, HEAD_RY, math.radians(HEAD_ROT)
    p1 = (c[0] - rx * math.cos(rot), c[1] - rx * math.sin(rot))
    p2 = (c[0] + rx * math.cos(rot), c[1] + rx * math.sin(rot))
    return p1, p2
STEM = (39.6 + NDX, 46.6 + NDY, 41.4 + NDX, 57.6 + NDY)           # x0, y0, x1, y1
FLAG = [(41.4 + NDX, 46.6 + NDY), (44.2 + NDX, 47.0 + NDY, 46.0 + NDX, 48.8 + NDY, 46.2 + NDX, 51.8 + NDY),
        (44.8 + NDX, 50.2 + NDY, 43.2 + NDX, 49.4 + NDY, 41.4 + NDX, 49.2 + NDY)]

# ---------- path strings
def pill_path(inset=0.0):
    x0, y0, x1, y1, r = PILL["x0"] + inset, PILL["y0"] + inset, PILL["x1"] - inset, PILL["y1"] - inset, R - inset
    return f"M{n(x0 + r)},{n(y0)} H{n(x1 - r)} A{n(r)},{n(r)} 0 0 1 {n(x1 - r)},{n(y1)} H{n(x0 + r)} A{n(r)},{n(r)} 0 0 1 {n(x0 + r)},{n(y0)} Z"

def disc_path():
    cx, cy = DISC_C; r = DISC_R
    return f"M{n(cx - r)},{n(cy)} a{n(r)},{n(r)} 0 1,0 {n(2 * r)},0 a{n(r)},{n(r)} 0 1,0 -{n(2 * r)},0 Z"

def note_head_path():
    (ax, ay), (bx, by) = head_points()
    return f"M{n(ax)},{n(ay)} A{n(HEAD_RX)},{n(HEAD_RY)} {n(HEAD_ROT)} 1,0 {n(bx)},{n(by)} A{n(HEAD_RX)},{n(HEAD_RY)} {n(HEAD_ROT)} 1,0 {n(ax)},{n(ay)} Z"

def note_stem_path():
    x0, y0, x1, y1 = STEM
    return f"M{n(x0)},{n(y0)} H{n(x1)} V{n(y1)} H{n(x0)} Z"

def note_flag_path():
    (sx, sy), c1, c2 = FLAG
    return (f"M{n(sx)},{n(sy)} C{n(c1[0])},{n(c1[1])} {n(c1[2])},{n(c1[3])} {n(c1[4])},{n(c1[5])} "
            f"C{n(c2[0])},{n(c2[1])} {n(c2[2])},{n(c2[3])} {n(c2[4])},{n(c2[5])} Z")

def note_path(): return note_head_path() + " " + note_stem_path() + " " + note_flag_path()

def bars_path():
    return " ".join(f"M{n(x)},{n(CY - h)} V{n(CY + h)}" for x, h in zip(BAR_X, BAR_HALF))

def tile_path(r=26): return f"M{r},0 H{108 - r} A{r},{r} 0 0 1 108,{r} V{108 - r} A{r},{r} 0 0 1 {108 - r},108 H{r} A{r},{r} 0 0 1 0,{108 - r} V{r} A{r},{r} 0 0 1 {r},0 Z"

# ---------- Android vectors
HEAD = '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt"\n    android:width="{w}dp"\n    android:height="{w}dp"\n    android:viewportWidth="{vp}"\n    android:viewportHeight="{vp}">\n'

def glow(path, hexcolor=GLOW):
    return f'''    <path android:pathData="{path}">
        <aapt:attr name="android:fillColor">
            <gradient android:type="radial" android:centerX="54" android:centerY="98" android:gradientRadius="84">
                <item android:offset="0" android:color="#FF{hexcolor[1:]}" />
                <item android:offset="1" android:color="#00{hexcolor[1:]}" />
            </gradient>
        </aapt:attr>
    </path>\n'''

def foreground_layers():
    return f'''    <path android:pathData="{pill_path()}">
        <aapt:attr name="android:fillColor">
            <gradient android:type="linear" android:startX="{PILL["x0"]}" android:startY="{PILL["y0"]}" android:endX="{PILL["x1"]}" android:endY="{PILL["y1"]}">
                <item android:offset="0" android:color="#FF{PILL_A[1:]}" />
                <item android:offset="1" android:color="#FF{PILL_B[1:]}" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:strokeWidth="1.1" android:pathData="{pill_path(0.55)}">
        <aapt:attr name="android:strokeColor">
            <gradient android:type="linear" android:startX="0" android:startY="{PILL["y0"]}" android:endX="0" android:endY="{PILL["y1"]}">
                <item android:offset="0" android:color="#B3FFFFFF" />
                <item android:offset="0.5" android:color="#1FFFFFFF" />
                <item android:offset="1" android:color="#0DFFFFFF" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:fillColor="#FF{DISC[1:]}" android:pathData="{disc_path()}" />
    <path android:fillColor="#FF{NOTE[1:]}" android:pathData="{note_path()}" />
    <path android:strokeColor="#FF{BARS[1:]}" android:strokeWidth="{BAR_W}" android:strokeLineCap="round" android:pathData="{bars_path()}" />\n'''

def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "w").write(text)

d = os.path.join(OUT_RES, "drawable")
# adaptive icon layers
write(f"{d}/ic_launcher_background.xml", HEAD.format(w=108, vp=108)
      + f'    <path android:fillColor="#FF{MIDNIGHT[1:]}" android:pathData="M0,0h108v108h-108z" />\n'
      + glow("M0,0h108v108h-108z") + "</vector>\n")
write(f"{d}/ic_launcher_foreground.xml", HEAD.format(w=108, vp=108) + foreground_layers() + "</vector>\n")
# one-colour version for themed icons (Android 13+)
write(f"{d}/ic_launcher_monochrome.xml", HEAD.format(w=108, vp=108)
      + f'    <path android:strokeColor="#FF000000" android:strokeWidth="3" android:pathData="{pill_path(1.5)}" />\n'
      + f'    <path android:fillColor="#FF000000" android:fillType="evenOdd" android:pathData="{disc_path()} {note_path()}" />\n'
      + f'    <path android:strokeColor="#FF000000" android:strokeWidth="{BAR_W}" android:strokeLineCap="round" android:pathData="{bars_path()}" />\n'
      + "</vector>\n")
# the logo inside the app: the whole tile
write(f"{d}/ic_logo.xml", HEAD.format(w=108, vp=108)
      + f'    <path android:fillColor="#FF{MIDNIGHT[1:]}" android:pathData="{tile_path()}" />\n'
      + glow(tile_path()) + foreground_layers() + "</vector>\n")
# notification icon: white, pill with the disc and bars cut out
bars_holes = " ".join(f"M{n(x)},{n(y)} h1.1 v{n(h)} h-1.1 Z" for x, y, h in [(11.6, 10.2, 3.6), (13.9, 9.0, 6.0), (16.2, 10.6, 2.8)])
write(f"{d}/ic_stat_islet.xml", HEAD.format(w=24, vp=24)
      + f'    <path android:fillColor="#FFFFFFFF" android:fillType="evenOdd" android:pathData="M7,7 H17 A5,5 0 0 1 17,17 H7 A5,5 0 0 1 7,7 Z M3.6,12 a3.4,3.4 0 1,0 6.8,0 a3.4,3.4 0 1,0 -6.8,0 Z {bars_holes}" />\n'
      + "</vector>\n")
write(f"{OUT_RES}/mipmap-anydpi-v26/ic_launcher.xml",
      '<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
      '    <background android:drawable="@drawable/ic_launcher_background" />\n'
      '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
      '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n')

# ---------- PNGs from the same numbers
S = 2048
K = S / 108.0
def hexrgb(h): return np.array([int(h[i:i + 2], 16) for i in (1, 3, 5)], dtype=np.float32)

def sample_ellipse(cx, cy, rx, ry, rot_deg, steps=180):
    t = np.linspace(0, 2 * math.pi, steps)
    rot = math.radians(rot_deg)
    x = cx + rx * np.cos(t) * math.cos(rot) - ry * np.sin(t) * math.sin(rot)
    y = cy + rx * np.cos(t) * math.sin(rot) + ry * np.sin(t) * math.cos(rot)
    return list(zip(x * K, y * K))

def bezier(p0, c1, c2, p3, steps=40):
    pts = []
    for i in range(steps + 1):
        t = i / steps; u = 1 - t
        pts.append((u**3 * p0[0] + 3 * u * u * t * c1[0] + 3 * u * t * t * c2[0] + t**3 * p3[0],
                    u**3 * p0[1] + 3 * u * u * t * c1[1] + 3 * u * t * t * c2[1] + t**3 * p3[1]))
    return pts

def mask_of(draw_fn):
    im = Image.new("L", (S, S), 0); draw_fn(ImageDraw.Draw(im)); return np.asarray(im, dtype=np.float32) / 255.0

def render(tile=True):
    yy, xx = np.mgrid[0:S, 0:S].astype(np.float32); xx /= K; yy /= K
    img = np.zeros((S, S, 3), np.float32); img[:] = hexrgb(MIDNIGHT)
    # violet glow from below
    dist = np.sqrt((xx - 54) ** 2 + (yy - 98) ** 2) / 84.0
    a = np.clip(1 - dist, 0, 1)[..., None]
    img = img * (1 - a) + hexrgb(GLOW) * a
    # the pill, in PixelPlay's gradient
    pill = mask_of(lambda dr: dr.rounded_rectangle([PILL["x0"] * K, PILL["y0"] * K, PILL["x1"] * K, PILL["y1"] * K], radius=R * K, fill=255))
    gx0, gy0, gx1, gy1 = PILL["x0"], PILL["y0"], PILL["x1"], PILL["y1"]
    t = np.clip(((xx - gx0) * (gx1 - gx0) + (yy - gy0) * (gy1 - gy0)) / ((gx1 - gx0) ** 2 + (gy1 - gy0) ** 2), 0, 1)[..., None]
    pill_rgb = hexrgb(PILL_A) * (1 - t) + hexrgb(PILL_B) * t
    img = img * (1 - pill[..., None]) + pill_rgb * pill[..., None]
    # the lit rim along the top edge (Islet's Glass theme)
    outer = mask_of(lambda dr: dr.rounded_rectangle([PILL["x0"] * K, PILL["y0"] * K, PILL["x1"] * K, PILL["y1"] * K], radius=R * K, fill=255))
    inner = mask_of(lambda dr: dr.rounded_rectangle([(PILL["x0"] + 1.1) * K, (PILL["y0"] + 1.1) * K, (PILL["x1"] - 1.1) * K, (PILL["y1"] - 1.1) * K], radius=(R - 1.1) * K, fill=255))
    ring = np.clip(outer - inner, 0, 1)
    vy = np.clip((yy - PILL["y0"]) / (PILL["y1"] - PILL["y0"]), 0, 1)
    rim_alpha = np.where(vy < 0.5, 0.70 - (0.70 - 0.12) * (vy / 0.5), 0.12 - 0.07 * ((vy - 0.5) / 0.5))
    ra = (ring * rim_alpha)[..., None]
    img = img * (1 - ra) + 255.0 * ra
    # disc, note, bars
    cx, cy = DISC_C
    disc = mask_of(lambda dr: dr.ellipse([(cx - DISC_R) * K, (cy - DISC_R) * K, (cx + DISC_R) * K, (cy + DISC_R) * K], fill=255))
    img = img * (1 - disc[..., None]) + hexrgb(DISC) * disc[..., None]
    def note(dr):
        dr.polygon(sample_ellipse(*HEAD_C, HEAD_RX, HEAD_RY, HEAD_ROT), fill=255)
        x0, y0, x1, y1 = STEM; dr.rectangle([x0 * K, y0 * K, x1 * K, y1 * K], fill=255)
        (sx, sy), c1, c2 = FLAG
        pts = bezier((sx, sy), c1[0:2], c1[2:4], c1[4:6]) + bezier(c1[4:6], c2[0:2], c2[2:4], c2[4:6])[1:]
        dr.polygon([(px * K, py * K) for px, py in pts], fill=255)
    nm = mask_of(note)
    img = img * (1 - nm[..., None]) + hexrgb(NOTE) * nm[..., None]
    def bars(dr):
        for x, h in zip(BAR_X, BAR_HALF):
            dr.rounded_rectangle([(x - BAR_W / 2) * K, (CY - h - BAR_W / 2) * K, (x + BAR_W / 2) * K, (CY + h + BAR_W / 2) * K], radius=BAR_W / 2 * K, fill=255)
    bm = mask_of(bars)
    img = img * (1 - bm[..., None]) + hexrgb(BARS) * bm[..., None]
    rgba = np.dstack([np.clip(img, 0, 255), np.full((S, S), 255, np.float32)]).astype(np.uint8)
    im = Image.fromarray(rgba, "RGBA")
    if tile:
        m = Image.new("L", (S, S), 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, S - 1, S - 1], radius=26 * K, fill=255)
        im.putalpha(m)
    return im

os.makedirs(OUT_ART, exist_ok=True)
full = render(tile=True)
full.resize((1024, 1024), Image.LANCZOS).save(f"{OUT_ART}/islet-icon-1024.png")
full.resize((512, 512), Image.LANCZOS).save(f"{OUT_ART}/islet-icon-512.png")
# how a round launcher mask would crop the adaptive icon (visual check only)
sq = render(tile=False).resize((432, 432), Image.LANCZOS)
cm = Image.new("L", (432, 432), 0); ImageDraw.Draw(cm).ellipse([36, 36, 396, 396], fill=255)   # the 72dp visible area
sq.putalpha(cm); sq.save(os.path.join(OUT_ART, "preview-round.png"))
# a small one, to check it stays readable
full.resize((96, 96), Image.LANCZOS).save(os.path.join(OUT_ART, "preview-96.png"))
print("done")
