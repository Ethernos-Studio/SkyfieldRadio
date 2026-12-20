"""Generate the Skyfield VHF-1 desktop transceiver draft model, textures and preview sheets.

Run with the JDK-bundled / workspace Python (needs Pillow and numpy):
    python model-draft/generate_model.py
Outputs: assets/skyfield/... under model-draft/, preview_iso.png, preview_front.png
"""
from pathlib import Path
import json
import math
import numpy as np
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
TEX = HERE / "assets" / "skyfield" / "textures" / "block"
MODEL = HERE / "assets" / "skyfield" / "models" / "block"
TEX.mkdir(parents=True, exist_ok=True)
MODEL.mkdir(parents=True, exist_ok=True)

W = 16

def new(dark):
    return Image.new("RGBA", (W, W), dark)

def px(im, x, y, c):
    im.putpixel((x, y), c)

def rect(im, box, c):
    ImageDraw.Draw(im).rectangle(box, fill=c)

# Palette
BASE = (30, 42, 51, 255)
DARK = (15, 22, 28, 255)
MID = (45, 61, 73, 255)
LIGHT = (78, 102, 117, 255)
TEAL = (93, 219, 180, 255)
TEAL_DIM = (42, 112, 94, 255)
ORANGE = (226, 138, 62, 255)
ORANGE_DARK = (119, 61, 24, 255)
BRASS = (196, 151, 80, 255)
BRASS_DARK = (98, 67, 31, 255)
WHITE = (234, 244, 235, 255)

# front panel base (detail boxes are drawn over this)
front = new(BASE)
rect(front, (0, 0, 15, 15), BASE)
rect(front, (0, 0, 15, 0), LIGHT)
rect(front, (0, 0, 0, 15), MID)
rect(front, (0, 15, 15, 15), DARK)
rect(front, (15, 0, 15, 15), DARK)
# subtler inner bevel
rect(front, (1, 1, 14, 1), MID)
for x in range(1, 15, 2):
    px(front, x, 14, LIGHT)
# little brand mark in the bottom-left, outside the knob area
for i, c in enumerate("SF"):
    # no tiny font here; two small teal marks
    px(front, 2 + i * 2, 11, TEAL)
    px(front, 2 + i * 2, 12, TEAL_DIM)
front.save(TEX / "transceiver_front.png")

# dark panel / sides
side = new(BASE)
rect(side, (0, 0, 15, 15), BASE)
rect(side, (0, 0, 15, 0), LIGHT)
rect(side, (0, 15, 15, 15), DARK)
for y in (5, 7, 9, 11):
    rect(side, (3, y, 12, y), DARK)
    rect(side, (3, y, 12, y), MID) if False else None
for y in (4, 6, 8, 10, 12):
    for x in range(4, 12, 2):
        px(side, x, y, LIGHT if y < 8 else DARK)
side.save(TEX / "transceiver_side.png")

top = new(BASE)
rect(top, (0, 0, 15, 15), BASE)
rect(top, (0, 0, 15, 0), LIGHT)
for y in range(3, 13, 2):
    for x in range(3, 13, 2):
        px(top, x, y, DARK if (x + y) % 4 else LIGHT)
rect(top, (1, 13, 14, 14), DARK)
top.save(TEX / "transceiver_top.png")

back = new(DARK)
rect(back, (0, 0, 15, 15), DARK)
for y in range(2, 14, 2):
    rect(back, (2, y, 13, y), MID)
for x in range(3, 13, 2):
    px(back, x, 1, LIGHT)
back.save(TEX / "transceiver_back.png")

bottom = new(DARK)
rect(bottom, (0, 0, 15, 15), DARK)
for x in range(2, 14, 3):
    rect(bottom, (x, 2, x + 1, 13), MID)
bottom.save(TEX / "transceiver_bottom.png")

panel = new(DARK)
rect(panel, (0, 0, 15, 15), DARK)
rect(panel, (0, 0, 15, 1), MID)
panel.save(TEX / "transceiver_panel.png")

# LCD: tiny pixel digits for a readout
font = {
    "0": ["111", "101", "101", "101", "111"],
    "1": ["010", "110", "010", "010", "111"],
    "2": ["111", "001", "111", "100", "111"],
    "3": ["111", "001", "111", "001", "111"],
    "4": ["101", "101", "111", "001", "001"],
    "5": ["111", "100", "111", "001", "111"],
    "6": ["111", "100", "111", "101", "111"],
    "7": ["111", "001", "010", "010", "010"],
    "8": ["111", "101", "111", "101", "111"],
    "9": ["111", "101", "111", "001", "111"],
    "F": ["111", "100", "110", "100", "100"],
    "M": ["101", "111", "111", "101", "101"],
    "W": ["101", "101", "101", "111", "101"],
    ".": ["000", "000", "000", "000", "010"],
}

def tiny_text(im, text, x0, y0, color, gap=1):
    x = x0
    for ch in text:
        g = font.get(ch)
        if g:
            for gy, row in enumerate(g):
                for gx, bit in enumerate(row):
                    if bit == "1":
                        px(im, x + gx, y0 + gy, color)
            x += len(g[0]) + gap
        else:
            x += 2

lcd = new((8, 24, 19, 255))
rect(lcd, (0, 0, 15, 15), (8, 24, 19, 255))
rect(lcd, (0, 0, 15, 0), TEAL_DIM)
rect(lcd, (0, 15, 15, 15), TEAL_DIM)
rect(lcd, (0, 0, 0, 15), TEAL_DIM)
rect(lcd, (15, 0, 15, 15), TEAL_DIM)
tiny_text(lcd, "145", 2, 1, TEAL)
tiny_text(lcd, "FM", 1, 9, WHITE)
tiny_text(lcd, "5W", 9, 9, WHITE)
lcd.save(TEX / "transceiver_lcd.png")

knob = new(DARK)
rect(knob, (0, 0, 15, 15), DARK)
# square front with round orange knob
for y in range(16):
    for x in range(16):
        d = math.hypot(x - 7.5, y - 7.5)
        if d <= 7.0:
            shade = max(0.0, min(1.0, 1.0 - d / 8.0))
            c = (int(135 + 80 * shade), int(68 + 70 * shade), int(24 + 36 * shade), 255)
            knob.putpixel((x, y), c)
            if 5.2 < d < 5.8:
                knob.putpixel((x, y), ORANGE_DARK)
knob.save(TEX / "transceiver_knob.png")

button = new(DARK)
rect(button, (0, 0, 15, 15), DARK)
for bx in (1, 5, 9, 13):
    rect(button, (bx, 3, bx + 2, 12), MID)
    rect(button, (bx, 3, bx + 2, 3), TEAL_DIM)
button.save(TEX / "transceiver_button.png")

grille = new(DARK)
rect(grille, (0, 0, 15, 15), DARK)
for y in range(1, 15, 2):
    for x in range(1, 15, 2):
        px(grille, x, y, LIGHT)
        if x + 1 < 15:
            px(grille, x + 1, y + 1, MID)
rect(grille, (0, 0, 15, 2), MID)
rect(grille, (0, 14, 15, 15), MID)
grille.save(TEX / "transceiver_grille.png")

brass = new(BRASS_DARK)
for y in range(16):
    for x in range(16):
        ring = max(0.0, 1.0 - abs(math.hypot(x - 7.5, y - 7.5) - 4.5) / 4.0)
        c = (int(120 + 100 * ring), int(85 + 80 * ring), int(35 + 50 * ring), 255)
        brass.putpixel((x, y), c)
    brass.putpixel((0, y), BRASS_DARK)
    brass.putpixel((15, y), BRASS_DARK)
brass.save(TEX / "transceiver_brass.png")

# ---------------------------------------------------------------------------
# Model: 16px high desktop VHF transceiver, front faces north (z low).
# ---------------------------------------------------------------------------
def faces(texture, north=None, south=None, east=None, west=None, up=None, down=None):
    return {
        "north": {"texture": north or texture},
        "south": {"texture": south or texture},
        "east": {"texture": east or texture},
        "west": {"texture": west or texture},
        "up": {"texture": up or texture},
        "down": {"texture": down or texture},
    }

elements = []

def add(name, frm, to, fs):
    elements.append({"name": name, "from": frm, "to": to, "faces": fs})

add("feet-0", [1.3, 0.0, 2.4], [3.0, 0.6, 4.2], faces("#panel"))
add("feet-1", [13.0, 0.0, 2.4], [14.7, 0.6, 4.2], faces("#panel"))
add("feet-2", [1.3, 0.0, 11.8], [3.0, 0.6, 13.6], faces("#panel"))
add("feet-3", [13.0, 0.0, 11.8], [14.7, 0.6, 13.6], faces("#panel"))
add("chassis", [1.0, 0.5, 1.5], [15.0, 9.0, 14.5],
    faces("#side", north="#front", south="#back", up="#top", down="#bottom"))
add("top-handle", [3.2, 9.0, 4.0], [12.8, 9.8, 5.4],
    faces("#panel", up="#top"))
add("lcd", [4.6, 4.4, 1.05], [11.6, 8.2, 1.55],
    faces("#panel", north="#lcd"))
add("knob-big", [2.0, 4.5, 0.85], [4.0, 7.0, 1.55], faces("#knob"))
add("knob-small", [2.0, 1.5, 0.85], [3.9, 3.4, 1.55], faces("#knob"))
add("buttons", [5.2, 1.45, 1.15], [11.5, 2.8, 1.55],
    faces("#panel", north="#button"))
add("speaker", [12.0, 1.5, 1.05], [14.4, 7.4, 1.55],
    faces("#panel", north="#grille"))
add("antenna-base", [12.0, 9.0, 10.0], [14.0, 10.8, 12.0], faces("#brass"))
add("antenna-stub", [12.6, 10.8, 10.6], [13.4, 14.0, 11.4], faces("#brass"))

model = {
    "parent": "minecraft:block/block",
    "textures": {
        "particle": "skyfield:block/transceiver_side",
        "front": "skyfield:block/transceiver_front",
        "side": "skyfield:block/transceiver_side",
        "top": "skyfield:block/transceiver_top",
        "back": "skyfield:block/transceiver_back",
        "bottom": "skyfield:block/transceiver_bottom",
        "panel": "skyfield:block/transceiver_panel",
        "lcd": "skyfield:block/transceiver_lcd",
        "knob": "skyfield:block/transceiver_knob",
        "button": "skyfield:block/transceiver_button",
        "grille": "skyfield:block/transceiver_grille",
        "brass": "skyfield:block/transceiver_brass",
    },
    "elements": elements,
}
(MODEL / "transceiver_draft.json").write_text(json.dumps(model, indent=2), encoding="utf-8")

# ---------------------------------------------------------------------------
# Tiny textured isometric/front renderer for the draft preview.
# ---------------------------------------------------------------------------
TEXTURES = {
    "#front": Image.open(TEX / "transceiver_front.png").convert("RGB"),
    "#side": Image.open(TEX / "transceiver_side.png").convert("RGB"),
    "#top": Image.open(TEX / "transceiver_top.png").convert("RGB"),
    "#back": Image.open(TEX / "transceiver_back.png").convert("RGB"),
    "#bottom": Image.open(TEX / "transceiver_bottom.png").convert("RGB"),
    "#panel": Image.open(TEX / "transceiver_panel.png").convert("RGB"),
    "#lcd": Image.open(TEX / "transceiver_lcd.png").convert("RGB"),
    "#knob": Image.open(TEX / "transceiver_knob.png").convert("RGB"),
    "#button": Image.open(TEX / "transceiver_button.png").convert("RGB"),
    "#grille": Image.open(TEX / "transceiver_grille.png").convert("RGB"),
    "#brass": Image.open(TEX / "transceiver_brass.png").convert("RGB"),
}

def texture_of(box, face):
    tex = box["faces"][face]["texture"]
    return TEXTURES[tex]

def quad_points_iso(box, face):
    x0, y0, z0 = box["from"]
    x1, y1, z1 = box["to"]
    if face == "north":
        return [(x0, y0, z0), (x1, y0, z0), (x0, y1, z0), (x1, y1, z0)]
    if face == "east":
        return [(x1, y0, z1), (x1, y0, z0), (x1, y1, z1), (x1, y1, z0)]
    if face == "up":
        return [(x0, y1, z1), (x1, y1, z1), (x0, y1, z0), (x1, y1, z0)]
    raise ValueError(face)

def quad_points_front(box, face):
    x0, y0, _ = box["from"]
    x1, y1, _ = box["to"]
    return [(x0, y0, 0), (x1, y0, 0), (x0, y1, 0), (x1, y1, 0)]

def face_center(box, face):
    x0, y0, z0 = box["from"]
    x1, y1, z1 = box["to"]
    if face == "north":
        return ((x0 + x1) / 2, (y0 + y1) / 2, z0)
    if face == "east":
        return (x1, (y0 + y1) / 2, (z0 + z1) / 2)
    if face == "up":
        return ((x0 + x1) / 2, y1, (z0 + z1) / 2)
    if face == "front":
        return ((x0 + x1) / 2, (y0 + y1) / 2, z0)
    raise ValueError(face)

def affine_to_source(p00, p10, p01, tex_w, tex_h):
    # p00 = bottom-left, p10 = bottom-right, p01 = top-left in screen pixels.
    # Map screen point -> source pixel; source bottom row is v=tex_h.
    a10 = np.array([p10[0] - p00[0], p10[1] - p00[1]])
    a01 = np.array([p01[0] - p00[0], p01[1] - p00[1]])
    m = np.array([[a10[0], a01[0]], [a10[1], a01[1]]])
    inv = np.linalg.inv(m)
    # u = inv00*(x-p00x) + inv01*(y-p00y); v = inv10*(x-p00x)+inv11*(y-p00y)
    # source_x = W*u; source_y = H*(1-v)
    px0, py0 = p00
    a = tex_w * inv[0, 0]
    b = tex_w * inv[0, 1]
    c = -tex_w * (inv[0, 0] * px0 + inv[0, 1] * py0)
    d = -tex_h * inv[1, 0]
    e = -tex_h * inv[1, 1]
    f = tex_h + tex_h * (inv[1, 0] * px0 + inv[1, 1] * py0)
    return (a, b, c, d, e, f)

def draw_face(canvas, tex, pts, shade):
    p00, p10, p01, p11 = pts
    w, h = canvas.size
    coeffs = affine_to_source(p00, p10, p01, tex.width, tex.height)
    layer = tex.transform((w, h), Image.Transform.AFFINE, coeffs, resample=Image.Resampling.NEAREST)
    layer = ImageEnhance.Brightness(layer).enhance(shade)
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).polygon([p00, p10, p11, p01], fill=255)
    canvas.paste(layer, (0, 0), mask)

def render_iso(width=640, height=520, ss=2):
    all_pts = []
    for box in elements:
        for face in ("north", "east", "up"):
            for q in quad_points_iso(box, face):
                all_pts.append(q)
    scale = 18.0 * ss
    c = math.cos(math.radians(30))
    s = 0.5
    raw = [((x - z) * c * scale, (x + z) * s * scale - y * scale) for x, y, z in all_pts]
    minx = min(p[0] for p in raw); maxx = max(p[0] for p in raw)
    miny = min(p[1] for p in raw); maxy = max(p[1] for p in raw)
    ox = (width * ss - (maxx - minx)) / 2 - minx
    oy = (height * ss - (maxy - miny)) / 2 - miny
    def proj(q):
        x, y, z = q
        return (ox + (x - z) * c * scale, oy + (x + z) * s * scale - y * scale)

    faces_draw = []
    for box in elements:
        for face in ("north", "east", "up"):
            pts = [proj(q) for q in quad_points_iso(box, face)]
            cx, cy, cz = face_center(box, face)
            depth = cx - cz + cy * 1.15
            shade = {"north": 0.92, "east": 0.78, "up": 1.12}[face]
            faces_draw.append((depth, box, face, pts, shade))
    faces_draw.sort(key=lambda item: item[0])
    canvas = gradient_background(width * ss, height * ss, (11, 20, 30), (27, 52, 66))
    # soft ground shadow
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.ellipse((width * ss * 0.22, height * ss * 0.70, width * ss * 0.83, height * ss * 0.91), fill=(0, 0, 0, 130))
    shadow = shadow.filter(ImageFilter.GaussianBlur(18 * ss))
    canvas = canvas.convert("RGBA")
    canvas.alpha_composite(shadow)
    canvas = canvas.convert("RGB")
    for _, box, face, pts, shade in faces_draw:
        draw_face(canvas, texture_of(box, {**{"north": "north", "east": "east", "up": "up"}}[face]), pts, shade)
        ImageDraw.Draw(canvas).line([pts[0], pts[1], pts[3], pts[2], pts[0]], fill=(10, 18, 22), width=ss)
    return canvas.resize((width, height), Image.Resampling.LANCZOS)

def render_front(width=520, height=430, ss=2):
    all_pts = []
    for box in elements:
        for q in quad_points_front(box, "front"):
            all_pts.append(q)
    max_x = max(q[0] for q in all_pts)
    min_y = min(q[1] for q in all_pts)
    max_y = max(q[1] for q in all_pts)
    scale = min((width * ss - 100 * ss) / max_x, (height * ss - 70 * ss) / max(1.0, max_y - min_y))
    ox = (width * ss - max_x * scale) / 2
    oy = (height * ss - (max_y - min_y) * scale) / 2 + (max_y) * scale * 0.04
    def proj(q):
        x, y, _ = q
        return (ox + x * scale, oy + (max_y - y) * scale)
    boxes_sorted = sorted(elements, key=lambda b: b["from"][2], reverse=True)
    canvas = gradient_background(width * ss, height * ss, (11, 20, 30), (27, 52, 66))
    for box in boxes_sorted:
        pts = [proj(q) for q in quad_points_front(box, "front")]
        tex = TEXTURES[box["faces"]["north"]["texture"]]
        draw_face(canvas, tex, pts, 0.98)
        ImageDraw.Draw(canvas).line([pts[0], pts[1], pts[3], pts[2], pts[0]], fill=(10, 18, 22), width=ss)
    return canvas.resize((width, height), Image.Resampling.LANCZOS)

def gradient_background(w, h, c0, c1):
    im = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(im)
    for y in range(h):
        t = y / max(1, h - 1)
        col = tuple(int(c0[i] + (c1[i] - c0[i]) * t) for i in range(3))
        d.line([(0, y), (w, y)], fill=col)
    return im

iso = render_iso()
frontshot = render_front()

# sheet with labels
sheet = Image.new("RGB", (1200, 620), (10, 18, 27))
sheet.paste(iso, (10, 66))
sheet.paste(frontshot, (670, 126))
draw = ImageDraw.Draw(sheet)
try:
    title_font = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 18)
    small_font = ImageFont.truetype("C:/Windows/Fonts/segoeui.ttf", 12)
except OSError:
    title_font = ImageFont.load_default()
    small_font = ImageFont.load_default()
draw.text((20, 10), "SKYFIELD VHF-1  /  desktop transceiver  /  model draft", font=title_font, fill=(235, 244, 240))
draw.text((20, 44), "ISOMETRIC  (textured draft model)", font=small_font, fill=(150, 180, 190))
draw.text((690, 92), "FRONT", font=small_font, fill=(150, 180, 190))
draw.line([(654, 72), (654, 586)], fill=(42, 68, 80), width=1)
draw.text((20, 596), "draft preview only - not yet integrated into the game", font=small_font, fill=(150, 180, 190))
iso.save(HERE / "preview_iso.png")
frontshot.save(HERE / "preview_front.png")
sheet.save(HERE / "preview_sheet.png")
print("wrote model draft and previews to", HERE)
