#!/usr/bin/env python3
"""Host-only prototype: exact UTC-day/track rollups, including SQLite REPLACE."""
import argparse
import random
import sqlite3
import time

DAY = 86_400_000
# UTC day index, including negative timestamps. No dependency on device timezone.
def day(column):
    return f'({column} / {DAY} - CASE WHEN {column} % {DAY} < 0 THEN 1 ELSE 0 END)'

FILTER = """(:pod = 0 OR t.content_type IS NULL OR t.content_type != 'PODCAST')
AND (:audio = 0 OR t.content_type IS NULL OR t.content_type != 'AUDIOBOOK')"""
ALBUM = """t.album IS NOT NULL AND TRIM(t.album) != ''
AND (em.release_type IS NULL OR LOWER(em.release_type) != 'single')"""
RAW = f"""SELECT COALESCE(SUM(le.playDuration),0), COUNT(le.id),
COUNT(DISTINCT le.track_id), COUNT(DISTINCT t.artist),
(SELECT COUNT(*) FROM (SELECT 1 FROM listening_events le JOIN tracks t ON le.track_id=t.id
 LEFT JOIN enriched_metadata em ON t.id=em.track_id
 WHERE le.timestamp BETWEEN :start AND :end AND {FILTER} AND {ALBUM}
 GROUP BY t.album,t.artist HAVING COUNT(DISTINCT t.id)>1))
FROM listening_events le JOIN tracks t ON le.track_id=t.id
WHERE le.timestamp BETWEEN :start AND :end AND {FILTER}"""
GROUPED = f"""WITH played AS (
 SELECT track_id,COUNT(*) AS plays,SUM(playDuration) AS millis
 FROM listening_events WHERE timestamp BETWEEN :start AND :end GROUP BY track_id
), eligible AS (
 SELECT p.track_id,p.plays,p.millis,t.artist,t.album FROM played p
 JOIN tracks t ON p.track_id=t.id WHERE {FILTER}
)
SELECT COALESCE(SUM(millis),0),COALESCE(SUM(plays),0),COUNT(*),COUNT(DISTINCT artist),
 (SELECT COUNT(*) FROM (SELECT 1 FROM eligible t
  LEFT JOIN enriched_metadata em ON t.track_id=em.track_id
  WHERE {ALBUM} GROUP BY t.album,t.artist HAVING COUNT(DISTINCT t.track_id)>1))
FROM eligible"""
ROLLUP = f"""WITH pieces AS (
 SELECT track_id, plays, millis FROM track_day_rollup
 WHERE day >= :first_day AND day < :last_day
 UNION ALL
 SELECT track_id,COUNT(*),SUM(playDuration) FROM listening_events
 WHERE timestamp>=:start AND timestamp<:first_ms GROUP BY track_id
 UNION ALL
 SELECT track_id,COUNT(*),SUM(playDuration) FROM listening_events
 WHERE timestamp>=:last_ms AND timestamp<=:end GROUP BY track_id
), played AS (
 SELECT track_id,SUM(plays) AS plays,SUM(millis) AS millis FROM pieces GROUP BY track_id
), eligible AS (
 SELECT p.track_id,p.plays,p.millis,t.artist,t.album FROM played p
 JOIN tracks t ON p.track_id=t.id WHERE {FILTER}
)
SELECT COALESCE(SUM(millis),0),COALESCE(SUM(plays),0),COUNT(*),COUNT(DISTINCT artist),
 (SELECT COUNT(*) FROM (SELECT 1 FROM eligible t
  LEFT JOIN enriched_metadata em ON t.track_id=em.track_id
  WHERE {ALBUM} GROUP BY t.album,t.artist HAVING COUNT(*)>1))
FROM eligible"""


def install(db):
    # Install and seed atomically. A day is dirty until all its tracks are rebuilt.
    db.execute('BEGIN IMMEDIATE')
    db.execute('CREATE TABLE track_day_rollup(day INTEGER NOT NULL, track_id INTEGER NOT NULL, plays INTEGER NOT NULL, millis INTEGER NOT NULL, PRIMARY KEY(day,track_id)) WITHOUT ROWID')
    db.execute('CREATE TABLE dirty_day(day INTEGER PRIMARY KEY)')
    db.execute(f'INSERT INTO dirty_day SELECT DISTINCT {day("timestamp")} FROM listening_events')
    # BEFORE INSERT is harmless on IGNORE: it only dirties an existing day. It also
    # catches a replaced primary key even with recursive_triggers OFF.
    db.execute(f'''CREATE TRIGGER rollup_before_insert BEFORE INSERT ON listening_events BEGIN
        INSERT OR IGNORE INTO dirty_day SELECT {day('timestamp')} FROM listening_events WHERE id=NEW.id;
    END''')
    for operation, references in [('INSERT', ['NEW']), ('DELETE', ['OLD']), ('UPDATE', ['OLD', 'NEW'])]:
        statements = ''.join(f'INSERT OR IGNORE INTO dirty_day VALUES ({day(ref + ".timestamp")});' for ref in references)
        db.execute(f'CREATE TRIGGER rollup_{operation.lower()} AFTER {operation} ON listening_events BEGIN {statements} END')
    db.commit()


def rebuild(db):
    days = [r[0] for r in db.execute('SELECT day FROM dirty_day ORDER BY day')]
    for d in days:
        db.execute('DELETE FROM track_day_rollup WHERE day=?', (d,))
        db.execute('''INSERT INTO track_day_rollup SELECT ?,track_id,COUNT(*),SUM(playDuration)
          FROM listening_events WHERE timestamp>=? AND timestamp<? GROUP BY track_id''', (d,d*DAY,(d+1)*DAY))
        db.execute('DELETE FROM dirty_day WHERE day=?', (d,))
    return len(days)


def params(start,end,pod,audio):
    first = -(-start // DAY)
    last = (end + 1) // DAY
    if first >= last:
        return dict(start=start,end=end,pod=pod,audio=audio,first_day=0,last_day=0,first_ms=start,last_ms=start)
    return dict(start=start,end=end,pod=pod,audio=audio,first_day=first,last_day=last,first_ms=first*DAY,last_ms=last*DAY)


def verify(db, ranges):
    # Refresh and read in the same transaction so concurrent writes cannot interleave.
    db.execute('BEGIN IMMEDIATE')
    rebuilt = rebuild(db)
    checks = 0
    for start,end in ranges:
        for pod in (0,1):
            for audio in (0,1):
                p = params(start,end,pod,audio)
                expected = db.execute(RAW,p).fetchone()
                actual = db.execute(ROLLUP,p).fetchone()
                assert actual == expected, (p,expected,actual)
                grouped = db.execute(GROUPED,p).fetchone()
                assert grouped == expected, (p,expected,grouped)
                checks += 2
    db.commit()
    return rebuilt, checks


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--events',type=int,default=100_000)
    args=parser.parse_args()
    rng=random.Random(58)
    db=sqlite3.connect(':memory:')
    db.executescript('''PRAGMA foreign_keys=ON; PRAGMA recursive_triggers=OFF;
      CREATE TABLE tracks(id INTEGER PRIMARY KEY,artist TEXT NOT NULL,album TEXT,content_type TEXT);
      CREATE TABLE enriched_metadata(track_id INTEGER PRIMARY KEY REFERENCES tracks(id) ON DELETE CASCADE,release_type TEXT);
      CREATE TABLE listening_events(id INTEGER PRIMARY KEY,track_id INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,timestamp INTEGER NOT NULL,playDuration INTEGER NOT NULL);
      CREATE INDEX event_time ON listening_events(timestamp,track_id,playDuration);''')
    for i in range(1,1001):
        db.execute('INSERT INTO tracks VALUES(?,?,?,?)',(i,f'Artist {i%41}', [None,'',' ',f'Album {i%13}',f'Album {i%7}'][i%5], [None,'MUSIC','PODCAST','AUDIOBOOK'][i%4]))
        if i%3: db.execute('INSERT INTO enriched_metadata VALUES(?,?)',(i, ['SINGLE','EP',None,'Album'][i%4]))
    db.executemany('INSERT INTO listening_events VALUES(?,?,?,?)',((i,rng.randint(1,1000),rng.randint(-2*DAY,90*DAY),rng.choice([0,1,59999,60000,60001,3600000])) for i in range(1,args.events+1)))
    db.commit()
    install(db)
    ranges=[(-3*DAY,100*DAY),(-DAY,-1),(-1,0),(0,DAY-1),(1,DAY),(DAY+123,3*DAY+456),(90*DAY,90*DAY),(200*DAY,201*DAY),(-DAY+1,DAY-2)]
    before=time.perf_counter()
    rebuilt,checks=verify(db,ranges)
    print(f'Initial: {rebuilt} days rebuilt; {checks} parity checks; {(time.perf_counter()-before):.3f}s')
    # REPLACE old ID across day and track with recursive triggers OFF, update duration,
    # move event across UTC midnight, insert historical row, delete, cascade track delete,
    # and change current metadata/content classification without touching the rollups.
    db.execute('INSERT OR REPLACE INTO listening_events VALUES(1,8,91*?,59999)',(DAY,))
    db.execute('UPDATE listening_events SET timestamp=?,playDuration=60001 WHERE id=2',(-DAY-1,))
    db.execute('UPDATE listening_events SET track_id=17 WHERE id=3')
    db.execute('DELETE FROM listening_events WHERE id=4')
    db.execute('INSERT INTO listening_events VALUES(?,?,?,?)',(args.events+1,9,DAY,1234))
    db.execute('INSERT OR IGNORE INTO listening_events VALUES(1,1,0,999)')
    db.execute('DELETE FROM tracks WHERE id=11')
    db.execute("UPDATE tracks SET artist='Renamed',album='Edited',content_type='MUSIC' WHERE id=8")
    db.execute("UPDATE enriched_metadata SET release_type='single' WHERE track_id=8")
    db.commit()
    rebuilt,checks=verify(db,ranges)
    print(f'Mutations: {rebuilt} days rebuilt; {checks} parity checks')
    # Rollback must restore raw events and dirty markers together.
    db.execute('BEGIN')
    db.execute('DELETE FROM listening_events')
    db.rollback()
    rebuilt,checks=verify(db,ranges)
    assert rebuilt==0
    print(f'Rollback: {rebuilt} days rebuilt; {checks} parity checks')
    # Read with clean buckets; compare broad-range raw, grouped and derived query timing.
    p=params(-3*DAY,100*DAY,0,0)
    for name,sql in [('raw',RAW),('grouped',GROUPED),('rollup',ROLLUP)]:
        times=[]
        for _ in range(5):
            start=time.perf_counter(); db.execute(sql,p).fetchone(); times.append(time.perf_counter()-start)
        print(f'{name}: median {sorted(times)[2]*1000:.1f} ms (host only)')
    db.execute('UPDATE listening_events SET playDuration=playDuration+1 WHERE id=1'); db.commit()
    rebuilt,checks=verify(db,ranges)
    assert rebuilt==1
    print(f'Single edit: {rebuilt} day rebuilt; {checks} parity checks')
    db.execute('DELETE FROM listening_events'); db.commit()
    rebuilt,checks=verify(db,ranges)
    assert db.execute('SELECT COUNT(*) FROM track_day_rollup').fetchone()[0]==0
    print(f'Clear history: {rebuilt} days rebuilt; {checks} parity checks')

if __name__=='__main__':
    main()
