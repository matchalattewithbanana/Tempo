#!/usr/bin/env python3
"""Opt-in host SQLite parity check; not an Android/Room performance benchmark."""
import argparse
from collections import Counter
from pathlib import Path
import re
import sqlite3
import time

ROOT = Path(__file__).resolve().parents[2]
DAO = ROOT / "app/src/main/java/me/avinas/tempo/data/local/dao/StatsTemporalQueries.kt"


def queries():
    source = DAO.read_text(encoding="utf-8")
    found = {}
    for sql, name in re.findall(
        r'@Query\(\s*"""(.*?)"""\s*,?\s*\)\s*suspend fun (\w+)\(',
        source, re.DOTALL,
    ):
        if name in ("getMoodRawData", "getMoodRawPage"):
            found[name] = sql
    if len(found) != 2:
        raise RuntimeError("Expected both mood queries in the current DAO")
    return found["getMoodRawData"], found["getMoodRawPage"]


def fixture(db, size):
    db.executescript("""
        CREATE TABLE tracks(id INTEGER PRIMARY KEY);
        CREATE TABLE enriched_metadata(
            track_id INTEGER UNIQUE, audio_features_json TEXT, tags TEXT, genres TEXT
        );
        CREATE TABLE listening_events(id INTEGER PRIMARY KEY, track_id INTEGER, timestamp INTEGER);
        CREATE INDEX event_time_track ON listening_events(timestamp, track_id);
    """)
    db.executemany("INSERT INTO tracks VALUES(?)", ((x,) for x in range(1, 101)))
    db.executemany("INSERT INTO enriched_metadata VALUES(?,?,?,?)", (
        (x, '{"energy":0.5,"valence":0.4}' if x % 3 == 0 else None,
         "rock" if x % 5 == 0 else None, "[]" if x % 7 == 0 else None)
        for x in range(1, 90)
    ))
    # Many equal timestamps deliberately cross page boundaries.
    db.executemany("INSERT INTO listening_events VALUES(?,?,?)", (
        (x, x % 100 + 1, 1000 + x // 1800) for x in range(1, size + 1)
    ))


def verify(db, old, new, start, end):
    expected = Counter(db.execute(old, {"startTime": start, "endTime": end}))
    got = Counter()
    cursor = (start, -(2**63))
    peak = pages = count = 0
    begin = time.perf_counter()
    while True:
        rows = db.execute(new, {
            "afterTimestamp": cursor[0], "afterId": cursor[1],
            "endTime": end, "pageSize": 512,
        }).fetchall()
        pages += 1
        peak = max(peak, len(rows))
        for event_id, stamp, *payload in rows:
            if (stamp, event_id) <= cursor:
                raise AssertionError("Non-increasing cursor: missing or duplicate event risk")
            cursor = (stamp, event_id)
            got[tuple(payload)] += 1
            count += 1
        if len(rows) < 512:
            break
    if got != expected or peak > 512:
        raise AssertionError("Mood query parity or batch bound failed")
    elapsed_ms = (time.perf_counter() - begin) * 1000
    print(f"{start}..{end}: {count} samples, {pages} pages, max {peak}; "
          f"host scan {elapsed_ms:.1f} ms; parity PASS")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--events", type=int, default=100_000)
    args = parser.parse_args()
    if not 1 <= args.events <= 1_000_000:
        parser.error("--events must be between 1 and 1000000")
    old, new = queries()
    db = sqlite3.connect(":memory:")
    try:
        fixture(db, args.events)
        last = 1000 + args.events // 1800
        for start, end in [(1000, last), (1000, 1000), (1001, 1001),
                           (999, 999), (last, last + 1)]:
            verify(db, old, new, start, end)
    finally:
        db.close()


if __name__ == "__main__":
    main()
