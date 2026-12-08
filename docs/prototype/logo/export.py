import sys
from PIL import Image
import logo
out = sys.argv[1]
open(out + '/logo.svg', 'w', newline='\n').write(logo.svg('blue'))
open(out + '/logo-white.svg', 'w', newline='\n').write(logo.svg('#fff'))
def gradient(size):
    im = Image.new('RGBA', (size, size))
    px = im.load()
    ax, ay, bx, by = 150 / 512.0 * size, 0, 362 / 512.0 * size, size
    dx, dy = bx - ax, by - ay
    n = dx * dx + dy * dy
    for y in range(size):
        for x in range(size):
            t = max(0, min(1, ((x + .5 - ax) * dx + (y + .5 - ay) * dy) / n))
            px[x, y] = (round(0x35 + (0x1a - 0x35) * t), round(0xb0 + (0x6f - 0xb0) * t), round(0xff + (0xf0 - 0xff) * t), 255)
    return im
for size in (16, 32, 128):
    im = gradient(size); im.putalpha(logo.mask(size)); im.save(out + '/logo%d.png' % size)
white = Image.new('RGBA', (512, 512), (255, 255, 255, 255)); white.putalpha(logo.mask(512)); white.save(out + '/logo-white.png')
