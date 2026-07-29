import cairo, math, os, json

# ---- Composition defined in a 108x108 adaptive-icon space, centred on (54,54).
# Android crops adaptive foregrounds to a 66dp-diameter safe circle (radius 33)
# on fully-round launcher masks. We define the art, measure its true extent,
# then auto-scale so all ESSENTIAL geometry lands inside radius 33.

C = 54.0
MINT   = (0x00/255, 0xE5/255, 0xA0/255)
ROSE   = (0xFF/255, 0x4D/255, 0x6D/255)
CARD   = (0x0D/255, 0x0D/255, 0x0F/255)
GREY   = (0x3A/255, 0x3A/255, 0x44/255)
GREY2  = (0x5C/255, 0x5C/255, 0x6A/255)
BLACK  = (0.0, 0.0, 0.0)

CARD_W, CARD_H, CARD_R = 35.0, 43.0, 6.5
CARD_CX, CARD_CY = 47.0, 44.0
CARD_ROT = math.radians(-9)
STROKE = 3.2

# specks: (cx, cy, r, alpha) -- a trail leaving the card's lower-right on one diagonal
# (cx, cy, r, alpha, essential) -- the smallest speck is decorative and is allowed
# to bleed past the safe circle rather than forcing the whole composition smaller.
SPECKS = [(64.0, 66.0, 4.9, 1.00, True), (71.0, 73.0, 3.1, 0.80, True),
          (76.8, 78.8, 2.0, 0.56, False)]

def rot(x, y, a):
    return x*math.cos(a) - y*math.sin(a), x*math.sin(a) + y*math.cos(a)

def art_points():
    """Every extreme point of the artwork, as (x, y, pad)."""
    pts = []
    for sx in (-1, 1):
        for sy in (-1, 1):
            # inset by the rounded-corner pullback along the diagonal
            px = sx*(CARD_W/2) - sx*CARD_R*0.293
            py = sy*(CARD_H/2) - sy*CARD_R*0.293
            rx, ry = rot(px, py, CARD_ROT)
            pts.append((CARD_CX+rx, CARD_CY+ry, STROKE/2))
    for cx, cy, r, _, essential in SPECKS:
        if essential:
            pts.append((cx, cy, r))
    return pts

def bbox_centre():
    pts = art_points()
    xs0 = min(x-p for x,_,p in pts); xs1 = max(x+p for x,_,p in pts)
    ys0 = min(y-p for _,y,p in pts); ys1 = max(y+p for _,y,p in pts)
    return (xs0+xs1)/2, (ys0+ys1)/2

W_CARD = 0.72   # visual weight of the card vs the trail
_bx, _by = bbox_centre()
_tx = W_CARD*CARD_CX + (1.0-W_CARD)*_bx
_ty = W_CARD*CARD_CY + (1.0-W_CARD)*_by
OFF_X, OFF_Y = (C - _tx), (C - _ty)

def extent():
    """Max radius from the icon centre, measured AFTER centring."""
    return max(math.hypot(x+OFF_X-C, y+OFF_Y-C) + p for x, y, p in art_points())

SAFE_R = 33.0
SCALE_FIT = min(1.0, SAFE_R / extent())

def rrect(cr, x, y, w, h, r):
    cr.new_sub_path()
    cr.arc(x+w-r, y+r,   r, -math.pi/2, 0)
    cr.arc(x+w-r, y+h-r, r, 0, math.pi/2)
    cr.arc(x+r,   y+h-r, r, math.pi/2, math.pi)
    cr.arc(x+r,   y+r,   r, math.pi, 1.5*math.pi)
    cr.close_path()

def draw_foreground(cr, px, bleed=1.0):
    """Draw art into a px-by-px surface. bleed=1.0 -> 108dp viewport."""
    s = px / 108.0
    cr.save()
    cr.scale(s, s)
    cr.translate(C, C); cr.scale(SCALE_FIT*bleed, SCALE_FIT*bleed); cr.translate(-C, -C)
    cr.translate(OFF_X, OFF_Y)

    # --- photo card
    cr.save()
    cr.translate(CARD_CX, CARD_CY); cr.rotate(CARD_ROT); cr.translate(-CARD_CX, -CARD_CY)
    rrect(cr, CARD_CX-CARD_W/2, CARD_CY-CARD_H/2, CARD_W, CARD_H, CARD_R)
    cr.set_source_rgb(*CARD); cr.fill_preserve()
    cr.set_source_rgb(*MINT); cr.set_line_width(STROKE); cr.stroke()

    # horizon + peak inside the card (mushes gracefully at small sizes)
    cr.set_source_rgb(*GREY2); cr.set_line_width(2.6)
    cr.set_line_cap(cairo.LINE_CAP_ROUND); cr.set_line_join(cairo.LINE_JOIN_ROUND)
    cr.move_to(CARD_CX-11.5, CARD_CY+12.0)
    cr.line_to(CARD_CX-2.5,  CARD_CY+2.5)
    cr.line_to(CARD_CX+3.5,  CARD_CY+8.5)
    cr.line_to(CARD_CX+8.0,  CARD_CY+4.0)
    cr.line_to(CARD_CX+12.0, CARD_CY+12.0)
    cr.stroke()

    # sun
    cr.set_source_rgb(*MINT)
    cr.arc(CARD_CX-8.5, CARD_CY-11.0, 3.6, 0, 2*math.pi); cr.fill()
    cr.restore()

    # --- sifted-out specks falling away
    for cx, cy, r, a, _ in SPECKS:
        cr.set_source_rgba(*ROSE, a)
        cr.arc(cx, cy, r, 0, 2*math.pi); cr.fill()

    cr.restore()

def render(px, path, background=True, bleed=1.0, round_mask=False):
    surf = cairo.ImageSurface(cairo.FORMAT_ARGB32, px, px)
    cr = cairo.Context(surf)
    if background:
        if round_mask:
            cr.arc(px/2, px/2, px/2, 0, 2*math.pi); cr.clip()
        cr.set_source_rgb(*BLACK); cr.paint()
    draw_foreground(cr, px, bleed)
    surf.write_to_png(path)

out = "/sessions/dazzling-keen-bardeen/mnt/outputs/icon"
# legacy mipmap PNGs (adaptive foreground is 1.5x the legacy visual size, so bleed up)
for name, px in [("mdpi",48),("hdpi",72),("xhdpi",96),("xxhdpi",144),("xxxhdpi",192)]:
    render(px, f"{out}/ic_launcher_{name}.png", bleed=1.52)
    render(px, f"{out}/ic_launcher_round_{name}.png", bleed=1.52, round_mask=True)
render(512, f"{out}/play_store_512.png", bleed=1.52)
render(432, f"{out}/adaptive_foreground_432.png", background=False)
render(320, f"{out}/preview_320.png", bleed=1.52)

print(json.dumps({"art_extent_dp": round(extent(),2), "safe_radius_dp": SAFE_R,
                  "scale_to_fit": round(SCALE_FIT,4), "centring_offset": [round(OFF_X,2), round(OFF_Y,2)]}, indent=2))
print("files:", sorted(os.listdir(out)))

# ------------------------------------------------------------------ #
#  Android vector drawables, emitted from the SAME geometry as the PNGs
#  so the adaptive icon can never drift out of sync with the rasters.
# ------------------------------------------------------------------ #
def hexof(rgb):
    return "#%02X%02X%02X" % tuple(int(round(c*255)) for c in rgb)

def rrect_path(w, h, r, cx, cy):
    x0, y0, x1, y1 = cx-w/2, cy-h/2, cx+w/2, cy+h/2
    return (f"M{x0+r:.2f},{y0:.2f} L{x1-r:.2f},{y0:.2f} "
            f"A{r:.2f},{r:.2f} 0 0 1 {x1:.2f},{y0+r:.2f} L{x1:.2f},{y1-r:.2f} "
            f"A{r:.2f},{r:.2f} 0 0 1 {x1-r:.2f},{y1:.2f} L{x0+r:.2f},{y1:.2f} "
            f"A{r:.2f},{r:.2f} 0 0 1 {x0:.2f},{y1-r:.2f} L{x0:.2f},{y0+r:.2f} "
            f"A{r:.2f},{r:.2f} 0 0 1 {x0+r:.2f},{y0:.2f} Z")

def circle_path(cx, cy, r):
    return (f"M{cx-r:.2f},{cy:.2f} A{r:.2f},{r:.2f} 0 1 0 {cx+r:.2f},{cy:.2f} "
            f"A{r:.2f},{r:.2f} 0 1 0 {cx-r:.2f},{cy:.2f} Z")

def foreground_xml(mono=False):
    L = []
    L.append('<?xml version="1.0" encoding="utf-8"?>')
    L.append('<!-- PicSift launcher %s. GENERATED by tools/icon/gen_icon.py -- edit the script, not this file. -->' % ('monochrome (themed-icon) layer' if mono else 'foreground'))
    L.append('<vector xmlns:android="http://schemas.android.com/apk/res/android"')
    L.append('    android:width="108dp" android:height="108dp"')
    L.append('    android:viewportWidth="108" android:viewportHeight="108">')
    L.append(f'  <group android:pivotX="{C}" android:pivotY="{C}"'
             f' android:scaleX="{SCALE_FIT:.4f}" android:scaleY="{SCALE_FIT:.4f}">')
    L.append(f'   <group android:translateX="{OFF_X:.2f}" android:translateY="{OFF_Y:.2f}">')
    # card, rotated as a group
    L.append(f'    <group android:pivotX="{CARD_CX}" android:pivotY="{CARD_CY}"'
             f' android:rotation="{math.degrees(CARD_ROT):.1f}">')
    L.append(f'     <path android:pathData="{rrect_path(CARD_W, CARD_H, CARD_R, CARD_CX, CARD_CY)}"')
    L.append(f'           android:fillColor="{"#00000000" if mono else hexof(CARD)}"')
    L.append(f'           android:strokeColor="{"#FFFFFF" if mono else hexof(MINT)}" android:strokeWidth="{STROKE}"'
             f' android:strokeLineJoin="round"/>')
    L.append(f'     <path android:pathData="M{CARD_CX-11.5:.2f},{CARD_CY+12.0:.2f}'
             f' L{CARD_CX-2.5:.2f},{CARD_CY+2.5:.2f} L{CARD_CX+3.5:.2f},{CARD_CY+8.5:.2f}'
             f' L{CARD_CX+8.0:.2f},{CARD_CY+4.0:.2f} L{CARD_CX+12.0:.2f},{CARD_CY+12.0:.2f}"')
    L.append(f'           android:strokeColor="{"#FFFFFF" if mono else hexof(GREY2)}" android:strokeWidth="2.6"'
             f' android:strokeLineCap="round" android:strokeLineJoin="round"/>')
    L.append(f'     <path android:pathData="{circle_path(CARD_CX-8.5, CARD_CY-11.0, 3.6)}"'
             f' android:fillColor="{"#FFFFFF" if mono else hexof(MINT)}"/>')
    L.append('    </group>')
    for cx, cy, r, a, _ in SPECKS:
        L.append(f'    <path android:pathData="{circle_path(cx, cy, r)}"'
                 f' android:fillColor="{"#FFFFFF" if mono else hexof(ROSE)}" android:fillAlpha="{a:.2f}"/>')
    L.append('   </group>')
    L.append('  </group>')
    L.append('</vector>')
    return "\n".join(L) + "\n"

BG = '''<?xml version="1.0" encoding="utf-8"?>
<!-- PicSift launcher background: flat true black, matching the app surface. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
  <path android:pathData="M0,0h108v108h-108z" android:fillColor="#000000"/>
</vector>
'''

LAUNCHER = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background"/>
    <foreground android:drawable="@drawable/ic_launcher_foreground"/>
    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>
</adaptive-icon>
'''

for fn, body in [("ic_launcher_foreground.xml", foreground_xml()),
                 ("ic_launcher_monochrome.xml", foreground_xml(mono=True)),
                 ("ic_launcher_background.xml", BG),
                 ("ic_launcher.xml", LAUNCHER)]:
    open(os.path.join(out, fn), "w").write(body)
print("vector drawables written")
