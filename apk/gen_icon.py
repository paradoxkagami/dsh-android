import os
import struct
import zlib

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'res', 'mipmap-xxxhdpi')

BG = (19, 19, 21)
GREEN = (62, 207, 142)
FAINT = (62, 207, 142)


def png(size):
    cx = cy = size / 2.0
    r_dot = size * 0.20
    r_ring_in = size * 0.30
    r_ring_out = size * 0.325
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            dx, dy = x - cx + 0.5, y - cy + 0.5
            d = (dx * dx + dy * dy) ** 0.5
            if d <= r_dot:
                row += bytes(GREEN)
            elif r_ring_in <= d <= r_ring_out:
                a = 0.55
                row += bytes(int(BG[i] + (FAINT[i] - BG[i]) * a) for i in range(3))
            else:
                row += bytes(BG)
        rows.append(bytes(row))
    raw = b''.join(rows)

    def chunk(tag, data):
        return (struct.pack('>I', len(data)) + tag + data
                + struct.pack('>I', zlib.crc32(tag + data) & 0xffffffff))

    ihdr = struct.pack('>IIBBBBB', size, size, 8, 2, 0, 0, 0)
    return (b'\x89PNG\r\n\x1a\n'
            + chunk(b'IHDR', ihdr)
            + chunk(b'IDAT', zlib.compress(raw, 9))
            + chunk(b'IEND', b''))


os.makedirs(OUT, exist_ok=True)
for s in (192, 512):
    p = os.path.join(OUT, 'ic_launcher%d.png' % s)
    with open(p, 'wb') as f:
        f.write(png(s))
    print('wrote', p, os.path.getsize(p))
