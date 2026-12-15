#!/data/data/com.termux/files/usr/bin/python3
import argparse
import re
import sys
import xml.etree.ElementTree as ET


def pb(b):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', b or '')
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1, y1, x2, y2)


def walk(node, depth):
    yield node, depth
    for c in list(node):
        yield from walk(c, depth + 1)


def redact_sensitive(label, is_password=False):
    if is_password:
        return '<PASSWORD>'
    # Mask 16-19 digit bank card numbers and 18-char PRC ID numbers
    label = re.sub(r'\b\d{16,19}\b', lambda m: m.group(0)[:4] + '****' + m.group(0)[-4:], label)
    label = re.sub(r'\b\d{17}[\dXx]\b', lambda m: m.group(0)[:4] + '**********' + m.group(0)[-4:], label)
    return label


def main():
    parser = argparse.ArgumentParser(description='List visible UI nodes with bounds from uiautomator XML')
    parser.add_argument('xml_path', nargs='?', default='/sdcard/ui.xml', help='Path to uiautomator dump XML')
    parser.add_argument('-n', '--limit', type=int, default=0, help='Max nodes to print (0 = unlimited)')
    args = parser.parse_args()

    try:
        tree = ET.parse(args.xml_path)
    except Exception as e:
        print('ERROR: cannot parse %s: %s' % (args.xml_path, e), file=sys.stderr)
        sys.exit(1)

    root = tree.getroot()
    print('screen=%s' % root.get('rotation'))

    seen = 0
    for node, depth in walk(root, 0):
        b = pb(node.get('bounds'))
        if not b:
            continue
        text = (node.get('text', '') or '').strip()
        desc = (node.get('content-desc', '') or '').strip()
        is_pwd = node.get('password') == 'true'
        label = redact_sensitive(text or desc, is_password=is_pwd) if (text or desc or is_pwd) else ''
        if not label:
            continue
        clickable = node.get('clickable') == 'true'
        cls = (node.get('class') or '').split('.')[-1]
        cx, cy = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
        print('%s d=%-2d %-16s bounds=%-22s center=(%4d,%4d) %s' % (
            'CLICK' if clickable else '     ', depth, cls, node.get('bounds'), cx, cy, repr(label)[:48]))
        seen += 1
        if args.limit > 0 and seen >= args.limit:
            print('... (truncated at %d; pass --limit 0 for all)' % args.limit)
            break


if __name__ == '__main__':
    main()
