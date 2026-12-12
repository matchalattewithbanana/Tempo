"""Disposable FTS lifecycle experiment. Never opens a Tempo database.

SQLite REPLACE deletes conflicting rows implicitly; recursive_triggers must
be enabled on every writer for the delete trigger to observe those rows.
This experiment uses one connection. It is not an Android deployment plan.
"""
import sqlite3


def setup(db):
    db.execute('PRAGMA recursive_triggers=ON')
    db.executescript("""CREATE VIRTUAL TABLE search_index USING fts5(title,artist,tokenize='trigram case_sensitive 1');
CREATE TABLE search_overflow(track_id INTEGER PRIMARY KEY);
INSERT INTO search_index(rowid,title,artist) SELECT id,lower(title),lower(artist) FROM tracks WHERE instr(title,char(0))=0 AND instr(artist,char(0))=0;
INSERT INTO search_overflow SELECT id FROM tracks WHERE instr(title,char(0))>0 OR instr(artist,char(0))>0;
CREATE TRIGGER search_insert AFTER INSERT ON tracks BEGIN
INSERT INTO search_index(rowid,title,artist) SELECT new.id,lower(new.title),lower(new.artist) WHERE instr(new.title,char(0))=0 AND instr(new.artist,char(0))=0;
INSERT INTO search_overflow SELECT new.id WHERE instr(new.title,char(0))>0 OR instr(new.artist,char(0))>0;
END;
CREATE TRIGGER search_delete AFTER DELETE ON tracks BEGIN
DELETE FROM search_index WHERE rowid=old.id;
DELETE FROM search_overflow WHERE track_id=old.id;
END;
CREATE TRIGGER search_update AFTER UPDATE OF id,title,artist ON tracks WHEN old.id IS NOT new.id OR old.title IS NOT new.title OR old.artist IS NOT new.artist BEGIN
DELETE FROM search_index WHERE rowid=old.id;
DELETE FROM search_overflow WHERE track_id=old.id;
INSERT INTO search_index(rowid,title,artist) SELECT new.id,lower(new.title),lower(new.artist) WHERE instr(new.title,char(0))=0 AND instr(new.artist,char(0))=0;
INSERT INTO search_overflow SELECT new.id WHERE instr(new.title,char(0))>0 OR instr(new.artist,char(0))>0;
END;""")


def baseline(db, field, q):
    return db.execute(
        f'SELECT id FROM tracks WHERE instr(lower({field}),lower(?))>0 ORDER BY title,id LIMIT 50',
        (q,),
    ).fetchall()


def hybrid(db, field, q, supported=True):
    if not supported or len(q)<3 or not q.isascii() or '\x00' in q:
        return baseline(db,field,q)
    phrase='"'+q.lower().replace('"','""')+'"'
    # FTS truncates text at an embedded NUL; include those rows separately.
    return db.execute(f'''WITH candidates AS (
        SELECT rowid AS id FROM search_index WHERE {field} MATCH ?
        UNION ALL SELECT track_id FROM search_overflow
    )
    SELECT t.id FROM candidates c JOIN tracks t ON t.id=c.id
    WHERE instr(lower(t.{field}),lower(?))>0
    ORDER BY t.title,t.id LIMIT 50''',(phrase,q)).fetchall()


def main():
    db=sqlite3.connect(':memory:')
    try:
        db.execute('CREATE TABLE tracks(id INTEGER PRIMARY KEY,title TEXT NOT NULL,artist TEXT NOT NULL,provider TEXT UNIQUE)')
        db.executemany('INSERT INTO tracks VALUES(?,?,?,?)',[
            (1,'Radiohead','Beyoncé','a'),
            (2,'hidden\x00Radiohead','a_b','b'),
            (3,'Dreams','head','c'),
            (4,'A"B','100%_Real','d'),
            (5,'空の音','hidden\x00Radiohead','e'),
        ])
        db.executemany('INSERT INTO tracks VALUES(?,?,?,?)',[
            (i, 'Radiohead '+str(i%9), 'head',str(i)) for i in range(20,140)
        ])
        db.commit()
        try:
            setup(db)
        except sqlite3.OperationalError as exc:
            print('FTS5 lifecycle test could not initialize:',exc)
            raise
        db.commit()
        queries=['','head','Radio','hidden','a_b','A"B','100%','Beyoncé',
                 'Beyonce','空','の音','A\x00B','missing','_','é']

        def check():
            safe={r[0] for r in db.execute('SELECT id FROM tracks WHERE instr(title,char(0))=0 AND instr(artist,char(0))=0')}
            unsafe={r[0] for r in db.execute('SELECT id FROM tracks')}-safe
            assert safe=={r[0] for r in db.execute('SELECT rowid FROM search_index')}
            assert unsafe=={r[0] for r in db.execute('SELECT track_id FROM search_overflow')}
            for field in ('title','artist'):
                for q in queries:
                    assert baseline(db,field,q)==hybrid(db,field,q),(field,q)
                    assert baseline(db,field,q)==hybrid(db,field,q,False),(field,q,'fallback')
            return len(queries)*4

        n=check()
        for sql,params in [
            ('INSERT INTO tracks VALUES(6,?,?,?)',('Radiohead','head','f')),
            ('UPDATE tracks SET title=?,artist=? WHERE id=6',('hidden\x00Radiohead','a_b')),
            ('UPDATE tracks SET id=7 WHERE id=6',()),
            ('DELETE FROM tracks WHERE id=7',()),
            ('INSERT OR REPLACE INTO tracks VALUES(8,?,?,?)',('Radiohead','head','a')),
        ]:
            db.execute(sql,params)
            db.commit()
            n+=check()
        db.execute('BEGIN')
        db.execute('UPDATE tracks SET title=? WHERE id=8',('missing',))
        n+=check()
        db.rollback()
        n+=check()
        print(sqlite3.sqlite_version,n,'comparisons passed')
    finally:
        db.close()


if __name__=='__main__':
    main()
