#!/usr/bin/env python3
import argparse
import os
import sys
from PIL import Image


def main():
    parser = argparse.ArgumentParser(description='Crop and generate Android mipmap launcher icons from a source image')
    parser.add_argument('src', help='Path to source image')
    parser.add_argument('--scale', type=float, default=0.72, help='Square crop ratio relative to image height (default: 0.72)')
    parser.add_argument('--top', type=float, default=0.02, help='Top offset ratio relative to image height (default: 0.02)')
    args = parser.parse_args()

    if not os.path.isfile(args.src):
        print('ERROR: source image not found:', args.src, file=sys.stderr)
        sys.exit(1)

    base = os.path.dirname(os.path.abspath(__file__))
    res = os.path.join(base, 'res')

    im = Image.open(args.src).convert('RGBA')
    w, h = im.size
    print('source', w, h)

    side = int(h * args.scale)
    left = max(0, (w - side) // 2)
    top = int(h * args.top)
    box = (left, top, left + side, top + side)
    print('crop box', box)

    icon = im.crop(box)
    sizes = {
        'mipmap-hdpi': 72,
        'mipmap-xhdpi': 96,
        'mipmap-xxhdpi': 144,
        'mipmap-xxxhdpi': 192,
    }

    for d, s in sizes.items():
        p = os.path.join(res, d)
        os.makedirs(p, exist_ok=True)
        icon.resize((s, s), Image.LANCZOS).save(os.path.join(p, 'ic_launcher.png'), 'PNG')
        print('wrote', d, s)

    preview = os.path.join(base, 'icon_preview.png')
    icon.resize((512, 512), Image.LANCZOS).save(preview, 'PNG')
    print('preview', preview)


if __name__ == '__main__':
    main()
