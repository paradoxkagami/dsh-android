#!/data/data/com.termux/files/usr/bin/python3
import sys, re
import xml.etree.ElementTree as ET

target = sys.argv[1]
path = sys.argv[2] if len(sys.argv) > 2 else '/sdcard/ui.xml'

try:
    tree = ET.parse(path)
except Exception as e:
    print('PARSE_FAIL ' + str(e))
    sys.exit(1)

hits = []
for node in tree.iter('node'):
    text = node.get('text', '') or ''
    desc = node.get('content-desc', '') or ''
    label = text if target in text else (desc if target in desc else None)
    if label is None:
        continue
    b = node.get('bounds', '')
    m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', b)
    if not m:
        continue
    x1, y1, x2, y2 = map(int, m.groups())
    hits.append({
        'label': label,
        'clickable': node.get('clickable'),
        'enabled': node.get('enabled'),
        'class': (node.get('class') or '').split('.')[-1],
        'center': ((x1 + x2) // 2, (y1 + y2) // 2),
        'bounds': b,
    })

if not hits:
    print('NOT_FOUND ' + target)
    sys.exit(2)

for h in hits:
    print('MATCH label=%r clickable=%s class=%s bounds=%s center=%d,%d' % (
        h['label'], h['clickable'], h['class'], h['bounds'], h['center'][0], h['center'][1]))

click = [h for h in hits if h['clickable'] == 'true']
pick = click[0] if click else hits[0]
print('TAP %d %d' % pick['center'])
