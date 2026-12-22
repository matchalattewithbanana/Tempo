import json
import unittest

from summarize_tracking_trace import compare_plays, summarize


def trace(*records, dropped=0):
    yield json.dumps({"version": 1, "dropped": dropped})
    for elapsed, event in records:
        yield json.dumps({"elapsed_ms": elapsed, "event": event})


class TrackingTraceSummaryTest(unittest.TestCase):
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

    def test_dropped_prefix_does_not_invent_an_outage_duration(self):
        report = summarize(trace((1000, "LISTENER_CONNECTED"), dropped=20))
        self.assertEqual(report["records_dropped"], 20)
        self.assertEqual(report["listener_disconnect_durations_ms"], [])

    def test_rejects_out_of_order_monotonic_time_and_an_unknown_schema(self):
        with self.assertRaises(ValueError):
            summarize(trace((2000, "PLAYER_STATE"), (1000, "PLAYER_STATE")))
        with self.assertRaises(ValueError):
            summarize(['{"version":2,"dropped":0}'])


if __name__ == "__main__":
    unittest.main()
