#!/data/data/com.termux/files/usr/bin/python3
import argparse
import re
import sys
import xml.etree.ElementTree as ET


def parse_bounds(b):
    m = re.match(r'\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', b or '')
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    if x2 <= x1 or y2 <= y1:
        return None
    return (x1, y1, x2, y2)


def center(b):
    return ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)


def walk(node, ancestors):
    yield node, ancestors
    for child in list(node):
        yield from walk(child, ancestors + [node])


def main():
    parser = argparse.ArgumentParser(description='Find UI node by text/content-desc and print TAP coordinates')
    parser.add_argument('target', help='Substring to match in text or content-desc')
    parser.add_argument('xml_path', nargs='?', default='/sdcard/ui.xml', help='Path to uiautomator dump XML')
    parser.add_argument('--all', action='store_true', help='Print all valid matches instead of only the first')
    parser.add_argument('--index', type=int, default=0, help='0-based index of valid match to select')
    args = parser.parse_args()

    try:
        tree = ET.parse(args.xml_path)
    except Exception as e:
        print('ERROR: cannot parse %s: %s' % (args.xml_path, e), file=sys.stderr)
        sys.exit(1)

    root = tree.getroot()
    matched = []
    for node, anc in walk(root, []):
        text = node.get('text', '') or ''
        desc = node.get('content-desc', '') or ''
        if args.target in text or args.target in desc:
            matched.append((node, anc, text or desc))

    if not matched:
        print('NOT_FOUND ' + args.target)
        sys.exit(2)

    valid = []
    for node, anc, label in matched:
        chain = []
        chosen = None
        for cand in [node] + list(reversed(anc)):
            cb = parse_bounds(cand.get('bounds'))
            if not cb:
                continue
            chain.append('%s:%s' % ((cand.get('class') or '').split('.')[-1], cand.get('bounds')))
            if chosen is None:
                chosen = (cand, cb)
            if cand.get('clickable') == 'true':
                chosen = (cand, cb)
                break
        if chosen is None:
            print('MATCH_NO_BOUNDS label=%r' % label)
            continue
        valid.append((node, label, chain, chosen[0], chosen[1]))

    if not valid:
        sys.exit(3)

    if args.all:
        targets = list(enumerate(valid))
    else:
        if args.index < 0 or args.index >= len(valid):
            print('ERROR: index %d out of range (valid matches: %d)' % (args.index, len(valid)), file=sys.stderr)
            sys.exit(4)
        targets = [(args.index, valid[args.index])]

    for idx, (node, label, chain, cand, cb) in targets:
        cx, cy = center(cb)
        print('MATCH[%d/%d] label=%r' % (idx, len(valid), label))
        print('  own_bounds=%s' % node.get('bounds'))
        print('  ancestor_chain=%s' % ' | '.join(chain[:5]))
        print('  target_class=%s clickable=%s bounds=%s' % (
            (cand.get('class') or '').split('.')[-1], cand.get('clickable'), cand.get('bounds')))
        print('TAP %d %d' % (cx, cy))


if __name__ == '__main__':
    main()
