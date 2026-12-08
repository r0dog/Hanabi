# Run "python export.py <icons folder>" to write logo.svg and the bitmaps.
# The Hanabi mark as geometry: two leaning stems cut on the slant, a bar, and a spark tip at each end.
# The figure is point symmetric about its centre. Coordinates are in a 512 box.
import sys
from PIL import Image, ImageDraw
LEAN = .116            # x moves left by this per unit down
W, CUT = 114.0, 66.0   # stem width; how far the slanted end drops across the stem
TOP, BOTTOM = 8.0, 504.0
GAP = 184.0            # between the stems
BAR = 78.0             # bar thickness
TIP, REACH = 34.0, 50.0  # spark: height on the stem's edge, and how far it sticks out

def stem(x0):
    lean = lambda y: x0 - LEAN * (y - TOP)
    return [(lean(TOP), TOP), (lean(TOP + CUT) + W, TOP + CUT), (lean(BOTTOM) + W, BOTTOM), (lean(BOTTOM - CUT), BOTTOM - CUT)]

def shapes():
    height = BOTTOM - TOP
    span = 2 * W + GAP + LEAN * height
    x0 = (512 - span) / 2 + LEAN * height   # left stem's top-left corner
    left, right = stem(x0), stem(x0 + W + GAP)
    cy = (TOP + BOTTOM) / 2
    y0, y1 = cy - BAR / 2, cy + BAR / 2
    edge_l = lambda y: x0 - LEAN * (y - TOP)
    edge_r = lambda y: x0 + W + GAP + W - LEAN * (y - TOP)
    bar = [(edge_l(y0), y0), (edge_r(y0), y0), (edge_r(y1), y1), (edge_l(y1), y1)]
    tip_l = [(edge_l(y0), y0), (edge_l(y0 + TIP * .45) - REACH, y0 + TIP * .45), (edge_l(y0 + TIP), y0 + TIP)]
    tip_r = [(edge_r(y1), y1), (edge_r(y1 - TIP * .45) + REACH, y1 - TIP * .45), (edge_r(y1 - TIP), y1 - TIP)]
    return [left, right, bar, tip_l, tip_r]

def mask(size, ss=8):
    im = Image.new('L', (size * ss, size * ss), 0)
    d = ImageDraw.Draw(im)
    k = size * ss / 512.0
    for poly in shapes(): d.polygon([(x * k, y * k) for x, y in poly], fill=255)
    return im.resize((size, size), Image.LANCZOS)

def svg(fill):
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">']
    if fill == 'blue':
        out.append('<defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="150" y1="0" x2="362" y2="512">'
                   '<stop offset="0" stop-color="#35b0ff"/><stop offset="1" stop-color="#1a6ff0"/></linearGradient></defs>')
    out.append('<g fill="%s">' % ('url(#g)' if fill == 'blue' else fill))
    for poly in shapes(): out.append('<polygon points="%s"/>' % ' '.join('%.1f,%.1f' % p for p in poly))
    out.append('</g></svg>')
    return '\n'.join(out) + '\n'

if __name__ == '__main__':
    m = mask(512)
    bg = Image.new('RGB', (512, 512), (0, 0, 0)); bg.paste((255, 255, 255), mask=m); bg.save('preview.png')
    print(shapes())
