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
    music_no_session_started_at = None
    listener_disconnect_durations = []
    music_gap_durations = []
    music_no_session_durations = []
    counts = Counter()
    clock_corrections = []
    previous_drift = None
    sessions = {}
    incomplete = set()
    finished = set()
    comparisons = []
    previous_overlap = None
    excess_ms = 0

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
            case "SESSION_STARTED" | "SESSION_RESUMED" | "SESSION_PAUSED" | "SESSION_FINALIZED":
                handle = nonnegative_int(event.get("session"), "session")
                kind = event["event"]
                if handle in finished:
                    raise ValueError("Event after finalization")
                if kind == "SESSION_STARTED":
                    state = nonnegative_int(event.get("state"), "state")
                    if state > 1 or handle in sessions or handle in incomplete:
                        raise ValueError("Invalid session start")
                    carried = nonnegative_int(event.get("duration_ms"), "duration_ms")
                    sessions[handle] = (carried, elapsed if state else None)
                elif handle not in sessions:
                    incomplete.add(handle)
                else:
                    total, started = sessions[handle]
                    if kind == "SESSION_RESUMED":
                        if started is None:
                            sessions[handle] = (total, elapsed)
                    else:
                        if started is not None:
                            total += elapsed - started
                        if kind == "SESSION_PAUSED":
                            sessions[handle] = (total, None)
                        else:
                            actual = nonnegative_int(event.get("duration_ms"), "duration_ms")
                            comparisons.append({
                                "session": handle, "elapsed_play_ms": total,
                                "finalized_ms": actual, "difference_ms": actual - total,
                            })
                            del sessions[handle]
                            finished.add(handle)
            case "PLAYER_STATE":
                for flag in ("remote", "muted"):
                    if event.get(flag) is True:
                        counts[flag] += 1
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
            case "MUSIC_WITHOUT_SESSION":
                if music_no_session_started_at is None:
                    music_no_session_started_at = elapsed
            case "MUSIC_WITHOUT_SESSION_ENDED":
                if music_no_session_started_at is not None:
                    music_no_session_durations.append(elapsed - music_no_session_started_at)
                    music_no_session_started_at = None
            case "PLAYER_OVERLAP":
                counts["PLAYER_OVERLAP"] += 1
                if previous_overlap is not None:
                    since, active = previous_overlap
                    excess_ms += (elapsed - since) * (active - 1)
                active = nonnegative_int(event.get("state", 0), "state")
                previous_overlap = (elapsed, active) if active >= 2 else None
            case "LISTENER_REBIND" | "YOUTUBE_METADATA_CANDIDATE":
                counts[event["event"]] += 1

    return {
        "records_dropped": dropped,
        "trace_truncated": dropped > 0,
        "replayed_sessions": comparisons,
        "sessions_missing_start": len(incomplete),
        "sessions_without_finalization": len(sessions),
        "remote_callbacks": counts["remote"],
        "zero_volume_callbacks": counts["muted"],
        "clock_corrections_ms": clock_corrections,
        "listener_disconnect_durations_ms": listener_disconnect_durations,
        "listener_disconnect_open_at_end": listener_disconnected_at is not None,
        "music_during_disconnect_durations_ms": music_gap_durations,
        "music_during_disconnect_open_at_end": music_gap_started_at is not None,
        "music_without_session_durations_ms": music_no_session_durations,
        "music_without_session_open_at_end": music_no_session_started_at is not None,
        "rebind_requests": counts["LISTENER_REBIND"],
        "shadow_excess_player_ms": excess_ms,
        "overlap_open_at_end": previous_overlap is not None,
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


def audit(comparison, measurements, trace_report=None):
    """Report limits separately so absence of samples can never imply a pass."""
    limits = {
        "recall_percent": (99, True),
        "extra_percent": (0.5, False),
        "median_error_ms": (2000, False),
        "p95_error_ms": (10000, False),
        "detection_ms": (120000, False),
        "recovery_or_nudge_ms": (300000, False),
        "kill_loss_ms": (10000, False),
        "history_delay_ms": (2000, False),
        "order_mismatches": (0, False),
        "unexplained_gaps": (0, False),
    }
    observations = {}
    for line in measurements:
        if not line.strip():
            continue
        row = json.loads(line)
        if not isinstance(row, dict) or not row:
            raise ValueError("Expected measurements as a nonempty object")
        for name, value in row.items():
            if name not in limits or name in comparison:
                raise ValueError("Unknown or calculated measurement")
            observations.setdefault(name, []).append(nonnegative_int(value, name))

    results = {}
    for name, (target, minimum) in limits.items():
        if name in comparison:
            value = comparison[name]
        else:
            value = max(observations.get(name, []), default=None)
        status = "unmeasured"
        if value is not None:
            met = value >= target if minimum else value <= target
            status = "pass" if met else "fail"
        if trace_report is not None and trace_report["trace_truncated"]:
            status = "invalid_trace"
        results[name] = {"value": value, "limit": target, "status": status}
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace", type=Path)
    parser.add_argument("--reference", type=Path, help="Independently matched play rows in JSON Lines")
    parser.add_argument("--measurements", type=Path, help="Independent device measurements in JSON Lines")
    args = parser.parse_args()
    try:
        with args.trace.open(encoding="utf-8") as lines:
            report = summarize(lines)
        if args.reference:
            with args.reference.open(encoding="utf-8") as lines:
                report["play_comparison"] = compare_plays(lines)
        if args.measurements:
            with args.measurements.open(encoding="utf-8") as lines:
                report["targets"] = audit(
                    report.get("play_comparison", compare_plays([])), lines, report
                )
    except (OSError, ValueError) as failure:
        parser.error(str(failure))
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
