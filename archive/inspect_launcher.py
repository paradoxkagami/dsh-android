import sqlite3
import sys

DB = '/data/data/com.sonymobile.home/databases/home_database.db'

conn = sqlite3.connect('file:%s?mode=ro' % DB, uri=True)
cur = conn.cursor()

cur.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")
tables = [r[0] for r in cur.fetchall()]
print('TABLES:', ', '.join(tables))

for t in tables:
    if 'favorit' in t.lower() or 'item' in t.lower() or 'shortcut' in t.lower():
        cur.execute('PRAGMA table_info(%s)' % t)
        cols = cur.fetchall()
        print('\n== %s ==' % t)
        for c in cols:
            print('  %-18s %s' % (c[1], c[2]))
        cur.execute('SELECT COUNT(*) FROM %s' % t)
        print('  rows=%d' % cur.fetchone()[0])

conn.close()
