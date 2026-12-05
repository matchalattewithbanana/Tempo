#!/usr/bin/env python3
"""Standalone SQLite parity/latency benchmark; no Gradle or device required.

Run from the repository root: python3 tools/performance/period_benchmark.py
Extracts the production DAO statement rather than maintaining a second copy.
"""
import argparse
import json
import random
import re
import sqlite3
import statistics
import time
from pathlib import Path

DAO = Path('app/src/main/java/me/avinas/tempo/data/local/dao/StatsOverviewQueries.kt')
DAY = 86_400_000
OLD_COUNT = 'SELECT COUNT(*) FROM listening_events WHERE timestamp >= ? AND timestamp <= ?'
OLD_TIME = 'SELECT COALESCE(SUM(playDuration), 0) FROM listening_events WHERE timestamp >= ? AND timestamp <= ?'


def query_from_source(path):
    source = path.read_text(encoding='utf-8')
    match = re.search(r'@Query\(\s*"""(\s*WITH current_period AS \([\s\S]*?)""",\s*\)\s*suspend fun getPeriodTotals\(', source)
    if not match:
        raise ValueError('getPeriodTotals SQL not found; review benchmark after DAO changes')
    return match[1].strip()


def benchmark(sql, size, repeats):
    db = sqlite3.connect(':memory:')
    try:
        db.executescript('''CREATE TABLE listening_events(id INTEGER PRIMARY KEY, timestamp INTEGER NOT NULL,
            track_id INTEGER NOT NULL, playDuration INTEGER NOT NULL, completionPercentage INTEGER NOT NULL);
            CREATE INDEX index_listening_events_stats ON listening_events(timestamp,track_id,playDuration,completionPercentage);''')
        rng = random.Random(58)
        db.executemany('INSERT INTO listening_events VALUES (?,?,?,?,?)',
                       ((i, rng.randrange(-2 * DAY, 366 * DAY), rng.randrange(1, 10001),
                         rng.choice((0, 1, 59_999, 60_000, 60_001, 3_600_000)), 50)
                        for i in range(1, size + 1)))
        db.commit()
        def old(bounds):
            a, b, c, d = bounds
            return (db.execute(OLD_COUNT, (a, b)).fetchone()[0],
                    db.execute(OLD_COUNT, (c, d)).fetchone()[0],
                    db.execute(OLD_TIME, (a, b)).fetchone()[0],
                    db.execute(OLD_TIME, (c, d)).fetchone()[0])
        def new(bounds):
            return db.execute(sql, dict(zip(('currentStart', 'currentEnd', 'previousStart', 'previousEnd'), bounds))).fetchone()
        cases = [(0, DAY - 1, -DAY, -1), (0, 365 * DAY, -2 * DAY, -1),
                 (-1, 0, 0, 0), (DAY, 0, 2 * DAY, DAY),
                 (400 * DAY, 401 * DAY, -5 * DAY, -4 * DAY)]
        for _ in range(25):
            a, b, c, d = sorted(rng.randrange(-3 * DAY, 370 * DAY) for _ in range(4))
            cases.append((a, c, b, d))
        for bounds in cases:
            assert old(bounds) == new(bounds), (size, bounds, old(bounds), new(bounds))
        # Alternate order to reduce systematic warm-cache bias. Both paths run on
        # the same connection and identical full-year/quarter range parameters.
        bounds = (0, 365 * DAY, 0, 91 * DAY)
        timings = {'old': [], 'new': []}
        for i in range(repeats):
            for name, fn in (('old', old), ('new', new)) if i % 2 == 0 else (('new', new), ('old', old)):
                start = time.perf_counter_ns()
                fn(bounds)
                timings[name].append((time.perf_counter_ns() - start) / 1_000_000)
        plan = [row[3] for row in db.execute('EXPLAIN QUERY PLAN ' + sql,
                dict(zip(('currentStart', 'currentEnd', 'previousStart', 'previousEnd'), bounds)))]
        return dict(events=size, parity_checks=len(cases), repeats=repeats,
                    old_median_ms=round(statistics.median(timings['old']), 3),
                    new_median_ms=round(statistics.median(timings['new']), 3),
                    old_samples_ms=timings['old'], new_samples_ms=timings['new'], plan=plan)
    finally:
        db.close()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dao', type=Path, default=DAO)
    parser.add_argument('--events', type=int, nargs='+', default=[1000, 25000, 100000, 500000, 1000000])
    parser.add_argument('--repeats', type=int, default=5)
    args = parser.parse_args()
    if args.repeats < 1 or any(size < 0 for size in args.events):
        parser.error('repeats must be positive and event counts nonnegative')
    sql = query_from_source(args.dao)
    print(json.dumps({'sqlite_version': sqlite3.sqlite_version, 'fixture_seed': 58}))
    for size in args.events:
        print(json.dumps(benchmark(sql, size, args.repeats)), flush=True)


if __name__ == '__main__':
    main()
