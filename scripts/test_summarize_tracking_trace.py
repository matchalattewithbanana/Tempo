import json
import unittest

from summarize_tracking_trace import audit, compare_plays, summarize


def trace(*records, dropped=0):
    yield json.dumps({"version": 1, "dropped": dropped})
    for elapsed, event in records:
        yield json.dumps({"elapsed_ms": elapsed, "event": event})


class TrackingTraceSummaryTest(unittest.TestCase):
    def test_replay_respects_pauses_concurrent_sessions_and_recovery(self):
        rows = [{"version": 1, "dropped": 2}]
        for elapsed, handle, edge, attrs in [
            (0, 5, "PAUSED", {}),
            (1, 6, "STARTED", {"state": 1, "duration_ms": 200}),
            (10, 7, "STARTED", {"state": 0, "duration_ms": 0}),
            (20, 7, "RESUMED", {}),
            (25, 7, "RESUMED", {}),
            (30, 6, "PAUSED", {}),
            (40, 6, "PAUSED", {}),
            (50, 7, "FINALIZED", {"duration_ms": 30}),
            (60, 6, "RESUMED", {}),
            (70, 6, "FINALIZED", {"duration_ms": 230}),
            (71, 8, "STARTED", {"state": 1, "duration_ms": 0}),
        ]:
            rows.append(dict(elapsed_ms=elapsed, session=handle, event="SESSION_" + edge, **attrs))
        result = summarize(map(json.dumps, rows))
        self.assertEqual(result, summarize(map(json.dumps, rows)))
        self.assertEqual(result["sessions_missing_start"], 1)
        self.assertEqual(result["sessions_without_finalization"], 1)
        self.assertEqual(result["replayed_sessions"], [
            dict(session=7, elapsed_play_ms=30, finalized_ms=30, difference_ms=0),
            dict(session=6, elapsed_play_ms=239, finalized_ms=230, difference_ms=-9),
        ])
        with self.assertRaises(ValueError):
            summarize(map(json.dumps, rows + [dict(rows[-2], elapsed_ms=72)]))

    def test_shadow_budget_counts_only_closed_intervals(self):
        rows = [{"version": 1, "dropped": 0}]
        for elapsed, active in [(10, 2), (13, 3), (18, 1), (30, 2)]:
            rows.append(dict(elapsed_ms=elapsed, state=active, event="PLAYER_OVERLAP"))
        result = summarize(map(json.dumps, rows))
        self.assertEqual(13, result["shadow_excess_player_ms"])
        self.assertTrue(result["overlap_open_at_end"])

    def test_slo_limits_use_worst_sample_and_require_evidence(self):
        empty = compare_plays([])
        measurements = ['{"detection_ms":120000,"history_delay_ms":2000}', '{"history_delay_ms":2001}']
        result = audit(empty, measurements)
        self.assertEqual("unmeasured", result["recall_percent"]["status"])
        self.assertEqual("pass", result["detection_ms"]["status"])
        self.assertEqual("fail", result["history_delay_ms"]["status"])
        self.assertEqual("unmeasured", result["order_mismatches"]["status"])
        with self.assertRaises(ValueError):
            audit(empty, ['{"recall_percent":100}'])

    def test_compares_missing_duplicate_and_unmatched_plays(self):
        rows = [
            {"expected_ms": 50000, "observed_ms": [52000, 50000]},
            {"expected_ms": 40000, "observed_ms": []},
            {"expected_ms": 30000, "observed_ms": [27000]},
            {"expected_ms": None, "observed_ms": [10000]},
        ]
        report = compare_plays(map(json.dumps, rows))
        self.assertEqual(report["missing_plays"], 1)
        self.assertEqual(report["extra_plays"], 2)
        self.assertEqual(report["extra_percent"], 50)
        self.assertAlmostEqual(report["recall_percent"], 200 / 3)
        self.assertEqual(report["median_error_ms"], 2500)
        self.assertEqual(report["p95_error_ms"], 3000)
        self.assertIsNone(compare_plays([])["recall_percent"])

    def test_truncated_trace_cannot_certify_a_passing_field_measurement(self):
        reference = compare_plays(['{"expected_ms":30000,"observed_ms":[30000]}'])
        truncated = summarize(trace((0, "LISTENER_CONNECTED"), dropped=1))
        report = audit(reference, ['{"detection_ms":1000}'], truncated)
        self.assertEqual("invalid_trace", report["recall_percent"]["status"])
        self.assertEqual("invalid_trace", report["detection_ms"]["status"])
        self.assertEqual("invalid_trace", report["kill_loss_ms"]["status"])

    def test_wall_clock_jump_does_not_change_the_elapsed_window(self):
        rows = [
            {"version": 1, "dropped": 0},
            {"elapsed_ms": 0, "wall_delta_ms": 0, "event": "LISTENER_DISCONNECTED"},
            {"elapsed_ms": 5000, "wall_delta_ms": -3595000, "event": "LISTENER_CONNECTED"},
        ]
        report = summarize(map(json.dumps, rows))
        self.assertEqual(report["clock_corrections_ms"], [-3600000])
        self.assertEqual(report["listener_disconnect_durations_ms"], [5000])

    def test_summarizes_closed_windows_and_reports_an_open_outage(self):
        report = summarize(trace(
            (0, "LISTENER_DISCONNECTED"),
            (0, "LISTENER_REBIND"),
            (250, "MUSIC_DURING_DISCONNECT"),
            (1000, "LISTENER_CONNECTED"),
            (1000, "MUSIC_DURING_DISCONNECT_ENDED"),
            (2000, "PLAYER_OVERLAP"),
            (2100, "YOUTUBE_METADATA_CANDIDATE"),
            (4000, "LISTENER_DISCONNECTED"),
        ))
        self.assertEqual(report["listener_disconnect_durations_ms"], [1000])
        self.assertEqual(report["music_during_disconnect_durations_ms"], [750])
        self.assertTrue(report["listener_disconnect_open_at_end"])
        self.assertFalse(report["music_during_disconnect_open_at_end"])
        self.assertEqual(report["rebind_requests"], 1)
        self.assertEqual(report["overlap_changes"], 1)
        self.assertEqual(report["metadata_candidates"], 1)

    def test_connected_music_without_session_is_reported_without_inventing_open_duration(self):
        report = summarize(trace(
            (0, "MUSIC_WITHOUT_SESSION_ENDED"),
            (100, "MUSIC_WITHOUT_SESSION"),
            (300, "MUSIC_WITHOUT_SESSION_ENDED"),
            (400, "MUSIC_WITHOUT_SESSION"),
        ))
        self.assertEqual([200], report["music_without_session_durations_ms"])
        self.assertTrue(report["music_without_session_open_at_end"])

    def test_dropped_prefix_does_not_invent_an_outage_duration(self):
        report = summarize(trace((1000, "LISTENER_CONNECTED"), dropped=20))
        self.assertEqual(report["records_dropped"], 20)
        self.assertTrue(report["trace_truncated"])
        self.assertFalse(summarize(trace())["trace_truncated"])
        self.assertEqual(report["listener_disconnect_durations_ms"], [])

    def test_rejects_out_of_order_monotonic_time_and_an_unknown_schema(self):
        with self.assertRaises(ValueError):
            summarize(trace((2000, "PLAYER_STATE"), (1000, "PLAYER_STATE")))
        with self.assertRaises(ValueError):
            summarize(['{"version":2,"dropped":0}'])


if __name__ == "__main__":
    unittest.main()
