"""Initial FTS5 timing experiment. Never opens a Tempo user's database.

Not a correctness-complete search: see audit_hybrid_search_lifecycle.py
for embedded-NUL handling and transactional index maintenance.
"""
import random
import sqlite3
import statistics
import time

WORDS = ['Radiohead','Dreams','Beyoncé','Beyonce','空の音','100%_Real','a_b','a b','Rock & Roll',"O'Brien",'A"B','Écho','Echo','ß','İ','A\x00B']
QUERIES = ['', 'Radio', 'head', 'ream', '空', 'の音', '100%', '_', 'a_b', 'Beyonce', 'beyoncé', 'Rock &', "O'Brien", 'A"B', 'É', 'é', 'ß', 'İ', 'missing', 'A\x00B', '0', '  ', '100%_Real', '"', 'radiohead 9', 'a b']

def baseline(db, field, query):
    return db.execute(f'SELECT id FROM tracks WHERE INSTR(LOWER({field}),LOWER(?))>0 ORDER BY title,id LIMIT 50', (query,)).fetchall()

def hybrid(db, field, query, supported):
    # Deliberately conservative: only ASCII queries with at least three characters.
    # The index contains SQLite LOWER values, not FTS's broader case fold.
    if not supported or len(query)<3 or not query.isascii() or '\x00' in query:
        return baseline(db,field,query)
    phrase='"'+query.lower().replace('"','""')+'"'
    try:
        return db.execute(f'''SELECT t.id FROM search_index f JOIN tracks t ON t.id=f.rowid
        WHERE f.{field} MATCH ? AND INSTR(LOWER(t.{field}),LOWER(?))>0
        ORDER BY t.title,t.id LIMIT 50''',(phrase,query)).fetchall()
    except sqlite3.OperationalError:
        return baseline(db,field,query)

def main():
    rng=random.Random(9)
    with sqlite3.connect(':memory:') as db:
        db.execute('CREATE TABLE tracks(id INTEGER PRIMARY KEY,title TEXT NOT NULL,artist TEXT NOT NULL)')
        db.execute('CREATE INDEX track_order ON tracks(title,artist)')
        db.executemany('INSERT INTO tracks VALUES (?,?,?)',[(i,rng.choice(WORDS)+' '+str(i%3000),rng.choice(WORDS)+' '+str(i%150)) for i in range(1,100001)])
        start=time.perf_counter()
        try:
            db.execute("CREATE VIRTUAL TABLE search_index USING fts5(title,artist,tokenize='trigram case_sensitive 1')")
            db.execute('INSERT INTO search_index(rowid,title,artist) SELECT id,LOWER(title),LOWER(artist) FROM tracks')
            supported=True
        except sqlite3.OperationalError as e:
            print('Trigram unavailable:',e); supported=False
        print('SQLite',sqlite3.sqlite_version,'index build ms',round((time.perf_counter()-start)*1000,2))
        for field in ('title','artist'):
            for q in QUERIES:
                expected=baseline(db,field,q)
                assert expected==hybrid(db,field,q,False),(field,q,'fallback')
                assert expected==hybrid(db,field,q,supported),(field,q,'indexed')
        print(len(QUERIES)*4,'comparisons passed (includes forced fallback)')
        for q in ('Radio','head','missing','a_b','100%_Real','Beyonce'):
            before=[];after=[]
            for _ in range(7):
                t=time.perf_counter();baseline(db,'title',q);before.append((time.perf_counter()-t)*1000)
                t=time.perf_counter();hybrid(db,'title',q,supported);after.append((time.perf_counter()-t)*1000)
            print(repr(q),round(statistics.median(before),3),round(statistics.median(after),3))
if __name__=='__main__':main()
