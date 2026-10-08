import contextlib
import hashlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

import client_generator as client
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "bench"))
import aggregate_b1 as aggregate


class W4DeliveryTest(unittest.TestCase):
    def test_retry_preserves_event_and_accepts_duplicate_ack(self):
        event = {"event_id": "same-id", "payload": {"soh": 90}}
        with patch.object(client, "post_event", side_effect=[(0, False), (200, True)]) as post, \
                patch.object(client.time, "sleep") as sleep:
            self.assertEqual((200, True, 2), client.post_event_with_retry("url", event))
        self.assertEqual([event, event], [call.args[1] for call in post.call_args_list])
        sleep.assert_called_once()

    def test_retryable_statuses_and_terminal_client_errors(self):
        for status in (429, 500, 503, 401, 422):
            with self.subTest(status=status), patch.object(client.time, "sleep"), \
                    patch.object(client, "post_event", side_effect=[(status, False), (200, False)]) as post:
                expected = (200, False, 2) if status in (429, 500, 503) else (status, False, 1)
                self.assertEqual(expected, client.post_event_with_retry("url", {}))
                self.assertEqual(expected[2], post.call_count)

    def test_retry_budget_is_finite(self):
        with patch.object(client, "post_event", return_value=(0, False)) as post, patch.object(client.time, "sleep"):
            self.assertEqual((0, False, 3), client.post_event_with_retry("url", {}, max_attempts=3))
            self.assertEqual(3, post.call_count)
        for attempts, backoff in ((0, 0.1), (1, -1), (1, float("nan"))):
            with self.assertRaises(ValueError):
                client.post_event_with_retry("url", {}, attempts, backoff)

    def test_late_correction_keeps_measurement_day(self):
        telemetry, _, _ = client.generate_dataset(days=2)
        originals = {event["event_id"]: event for event in telemetry if event["payload"]["revision"] == 1}
        corrections = [event for event in telemetry if event["payload"]["revision"] == 2]
        self.assertTrue(corrections)
        for event in corrections:
            day = (client.datetime.fromisoformat(event["occurred_at"]).date() - client.START_DATE.date()).days
            original = originals[client.event_id(f"tel-d{day}-v{event['payload']['vehicle_id']}-r1")]
            self.assertEqual(original["occurred_at"], event["occurred_at"])
            self.assertGreater(event["payload"]["odometer"], original["payload"]["odometer"])

    def test_drain_retries_same_payload_and_fails_if_pending_remains(self):
        for recover in (True, False):
            with self.subTest(recover=recover), tempfile.TemporaryDirectory() as directory:
                output = Path(directory) / "result.json"
                with patch.object(client, "post_event_with_retry", return_value=(503, False, 1)) as initial, \
                        patch.object(client, "post_event", return_value=(200, True)) as drain, \
                        patch.object(client.time, "sleep"), \
                        patch.object(client.time, "monotonic", side_effect=[0, 0, 0, 61, 61, 61, 61, 61, 62, 63]), \
                        contextlib.redirect_stdout(io.StringIO()):
                    client.run_benchmark("url", result_file=str(output), run_id="run", client_id="client",
                                         drain_budget=120 if recover else 0)
                result = json.loads(output.read_text())
                self.assertEqual(1, result["total_events"])
                if recover:
                    self.assertEqual(initial.call_args.args[1], drain.call_args.args[1])
                    self.assertEqual((0, 1, 2), (result["pending_count"], result["duplicate_ack_count"], result["total_requests"]))
                else:
                    self.assertEqual((1, 1), (result["pending_count"], result["lost_count"]))
                    drain.assert_not_called()

    def test_manifest_precedes_first_attempt_and_counts_events_separately(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "result.json"
            manifest = Path(directory) / "manifest-run-client.jsonl"
            calls = []
            def network(url, event):
                self.assertEqual(event["event_id"], json.loads(manifest.read_text())["event_id"])
                calls.append(json.dumps(event, sort_keys=True))
                return (0, False) if len(calls) == 1 else (200, True)
            with patch.object(client, "post_event", side_effect=network), patch.object(client.time, "sleep"), \
                    patch.object(client.time, "monotonic", side_effect=[0, 0, 0, 0.01, 61, 61, 61]), \
                    contextlib.redirect_stdout(io.StringIO()):
                client.run_benchmark("url", result_file=str(output), run_id="run", client_id="client")
            result = json.loads(output.read_text())
            self.assertEqual(calls[0], calls[1])
            self.assertEqual((1, 2, 1, 0), (result["total_events"], result["total_requests"],
                             result["duplicate_ack_count"], result["duplicated_count"]))
            eid = json.loads(manifest.read_text())["event_id"]
            self.assertEqual(hashlib.sha256((eid + "\n").encode()).hexdigest(), result["manifest_sha256"])
            self.assertEqual("PASS", aggregate.summarize("run", [result], {"client": [eid]})["status"])
            unacknowledged = dict(result, acked_count=0, lost_count=1, duplicate_ack_count=0)
            self.assertEqual("PASS", aggregate.summarize("run", [unacknowledged], {"client": [eid]})["status"])
            pending = aggregate.summarize("run", [unacknowledged], {})
            self.assertEqual(("FAIL", 1), (pending["status"], pending["pending_count"]))
            wrong = client.event_id("unexpected")
            mismatch = aggregate.summarize("run", [result], {"client": [wrong]})
            self.assertEqual(("FAIL", 1, 1), (mismatch["status"], mismatch["lost_count"], mismatch["unexpected_count"]))
            self.assertEqual("FAIL", aggregate.summarize("run", [result], {"client": [eid, eid]})["status"])
            self.assertEqual("FAIL", aggregate.summarize("run", [result], {"client": [eid], "rogue": [wrong]})["status"])
            with self.assertRaises(ValueError):
                aggregate.summarize("run", [result, result], {"client": [eid]})
            result["manifest_sha256"] = "invalid"
            with self.assertRaises(ValueError):
                aggregate.summarize("run", [result], {"client": [eid]})


if __name__ == "__main__":
    unittest.main()
