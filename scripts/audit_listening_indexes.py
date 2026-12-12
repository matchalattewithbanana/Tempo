"""Compare declared listening-event index prefixes on a synthetic SQLite fixture.

This is deliberately not a Room migration or a complete workload benchmark.
Run with Python 3; no third-party dependencies.
"""
import random
import sqlite3
import time

rng = random.Random(23)
rows = [
    (i, rng.randrange(1, 5001), 1700000000000 + i * 180000,
     rng.randrange(1000, 240000), rng.randrange(101),
     "player" + str(rng.randrange(8)), int(rng.random() < .15),
     int(rng.random() < .05), f"s{i}", f"f{i}")
    for i in range(1, 100001)
]
indexes = {
    "track": "track_id", "session": "session_id", "skip": "was_skipped",
    "replay": "is_replay", "source": "source", "source_time": "source,timestamp",
    "time_track": "timestamp,track_id", "track_time": "track_id,timestamp",
    "stats": "timestamp,track_id,playDuration,completionPercentage",
    "fingerprint": "content_fingerprint",
}
queries = [
    ("track history", "SELECT * FROM listening_events WHERE track_id=? ORDER BY timestamp DESC", (123,)),
    ("source count", "SELECT count(*) FROM listening_events WHERE source=?", ("player1",)),
    ("source range", "SELECT count(*) FROM listening_events WHERE source=? AND timestamp BETWEEN ? AND ?", ("player1", 1700000000000, 1709000000000)),
    ("range counts", "SELECT count(*),sum(playDuration) FROM listening_events WHERE timestamp BETWEEN ? AND ?", (1700000000000, 1709000000000)),
    ("track count", "SELECT count(*) FROM listening_events WHERE track_id=?", (123,)),
    ("history page", "SELECT id,timestamp FROM listening_events WHERE timestamp>=? ORDER BY timestamp,id LIMIT 512", (1705000000000,)),
    ("replay", "SELECT count(*) FROM listening_events WHERE timestamp BETWEEN ? AND ? AND is_replay=1", (1700000000000, 1709000000000)),
    ("fingerprint", "SELECT id FROM listening_events WHERE content_fingerprint=?", ("f123",)),
]


def build(drop):
    db = sqlite3.connect(":memory:")
    db.execute("CREATE TABLE listening_events(id INTEGER PRIMARY KEY,track_id INTEGER,timestamp INTEGER,playDuration INTEGER,completionPercentage INTEGER,source TEXT,was_skipped INTEGER,is_replay INTEGER,session_id TEXT,content_fingerprint TEXT)")
    for name, cols in indexes.items():
        if name not in drop:
            db.execute(f"CREATE INDEX idx_{name} ON listening_events({cols})")
    start = time.perf_counter()
    db.executemany("INSERT INTO listening_events VALUES (?,?,?,?,?,?,?,?,?,?)", rows)
    db.commit()
    elapsed = (time.perf_counter() - start) * 1000
    db.execute("ANALYZE")
    return db, elapsed


if __name__ == "__main__":
    old, old_ms = build(set())
    new, new_ms = build({"track", "source", "time_track"})
    try:
        print("SQLite:", sqlite3.sqlite_version, "insert ms:", round(old_ms, 2), round(new_ms, 2))
        print("Pages:", old.execute("PRAGMA page_count").fetchone()[0],
              new.execute("PRAGMA page_count").fetchone()[0])
        for name, query, params in queries:
            assert old.execute(query, params).fetchall() == new.execute(query, params).fetchall(), name
            print(name, "before", old.execute("EXPLAIN QUERY PLAN " + query, params).fetchall(),
                  "after", new.execute("EXPLAIN QUERY PLAN " + query, params).fetchall())
        print(f"{len(queries)}/{len(queries)} result comparisons passed")
    finally:
        old.close()
        new.close()
