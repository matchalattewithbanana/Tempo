#!/usr/bin/env python3
"""Summarize a local Tempo tracking trace without media or account data."""

import argparse
from collections import Counter
import json
from statistics import median
from pathlib import Path


def nonnegative_int(value, field):
    if type(value) is not int or value < 0:
        raise ValueError(f"{field} must be a nonnegative integer")
    return value


def summarize(lines):
    rows = iter(lines)
    header = json.loads(next(rows, "{}"))
    if not isinstance(header, dict) or header.get("version") != 1:
        raise ValueError("Expected a Tempo tracking trace with schema version 1")
    dropped = nonnegative_int(header.get("dropped"), "dropped")
    last_elapsed = -1
    listener_disconnected_at = None
    music_gap_started_at = None
    listener_disconnect_durations = []
    music_gap_durations = []
    counts = Counter()
    clock_corrections = []
    previous_drift = None

    for line in rows:
        if not line.strip():
            continue
        event = json.loads(line)
        if not isinstance(event, dict) or not isinstance(event.get("event"), str):
            raise ValueError("Expected a named event")
        elapsed = nonnegative_int(event.get("elapsed_ms"), "elapsed_ms")
        if elapsed < last_elapsed:
            raise ValueError("elapsed_ms must be in recording order")
        last_elapsed = elapsed
        if "wall_delta_ms" in event:
            wall = event["wall_delta_ms"]
            if type(wall) is not int:
                raise ValueError("wall_delta_ms must be an integer")
            drift = wall - elapsed
            if previous_drift is not None and abs(drift - previous_drift) >= 1000:
                clock_corrections.append(drift - previous_drift)
            previous_drift = drift

        match event["event"]:
            case "LISTENER_DISCONNECTED":
                if listener_disconnected_at is None:
                    listener_disconnected_at = elapsed
            case "LISTENER_CONNECTED":
                if listener_disconnected_at is not None:
                    listener_disconnect_durations.append(elapsed - listener_disconnected_at)
                    listener_disconnected_at = None
            case "MUSIC_DURING_DISCONNECT":
                if music_gap_started_at is None:
                    music_gap_started_at = elapsed
            case "MUSIC_DURING_DISCONNECT_ENDED":
                if music_gap_started_at is not None:
                    music_gap_durations.append(elapsed - music_gap_started_at)
                    music_gap_started_at = None
            case "LISTENER_REBIND" | "PLAYER_OVERLAP" | "YOUTUBE_METADATA_CANDIDATE":
                counts[event["event"]] += 1

    return {
        "records_dropped": dropped,
        "clock_corrections_ms": clock_corrections,
        "listener_disconnect_durations_ms": listener_disconnect_durations,
        "listener_disconnect_open_at_end": listener_disconnected_at is not None,
        "music_during_disconnect_durations_ms": music_gap_durations,
        "music_during_disconnect_open_at_end": music_gap_started_at is not None,
        "rebind_requests": counts["LISTENER_REBIND"],
        "overlap_changes": counts["PLAYER_OVERLAP"],
        "metadata_candidates": counts["YOUTUBE_METADATA_CANDIDATE"],
    }


def compare_plays(lines):
    """Score independently matched reference plays, counting each extra observation once."""
    expected = matched = observed = 0
    errors = []
    for line in lines:
        if not line.strip():
            continue
        row = json.loads(line)
        if not isinstance(row, dict) or "expected_ms" not in row:
            raise ValueError("Each reference row requires expected_ms")
        actual = row.get("observed_ms")
        if not isinstance(actual, list):
            raise ValueError("observed_ms must be a list")
        for duration in actual:
            nonnegative_int(duration, "observed_ms")
        observed += len(actual)
        if row["expected_ms"] is None:
            continue
        duration = nonnegative_int(row["expected_ms"], "expected_ms")
        expected += 1
        if actual:
            matched += 1
            errors.append(abs(actual[0] - duration))

    errors.sort()
    return {
        "expected_plays": expected,
        "observed_plays": observed,
        "missing_plays": expected - matched,
        "extra_plays": observed - matched,
        "recall_percent": 100 * matched / expected if expected else None,
        "extra_percent": 100 * (observed - matched) / observed if observed else None,
        "median_error_ms": median(errors) if errors else None,
        "p95_error_ms": errors[(95 * len(errors) - 1) // 100] if errors else None,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace", type=Path)
    parser.add_argument("--reference", type=Path, help="Independently matched play rows in JSON Lines")
    args = parser.parse_args()
    try:
        with args.trace.open(encoding="utf-8") as lines:
            report = summarize(lines)
        if args.reference:
            with args.reference.open(encoding="utf-8") as lines:
                report["play_comparison"] = compare_plays(lines)
    except (OSError, ValueError) as failure:
        parser.error(str(failure))
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
