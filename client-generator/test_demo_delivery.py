import contextlib
import io
import sys
import unittest
from unittest.mock import patch
import client_generator as client


class DemoDeliveryTest(unittest.TestCase):
    def test_default_push_covers_every_day_of_the_export_window(self):
        delivered = []
        with patch.object(sys, "argv", ["generator", "--mode", "push", "--telemetry-only"]), \
                patch.object(client, "post_event_with_retry", side_effect=lambda url, event, *args: (delivered.append(event) or (200, False, 1))), \
                patch.object(client.time, "sleep"), contextlib.redirect_stdout(io.StringIO()):
            client.main()
        days = {client.datetime.fromisoformat(e["occurred_at"]).date() for e in delivered}
        self.assertEqual({(client.START_DATE + client.timedelta(days=d)).date() for d in range(30)}, days)
        self.assertEqual({"telemetry.ping"}, {e["event_type"] for e in delivered})
        self.assertEqual(len(delivered), len({e["event_id"] for e in delivered}))

    def test_partial_window_filters_fleet_and_failed_delivery_exits_nonzero(self):
        telemetry = [{"event_id": "tel", "event_type": "telemetry.ping", "occurred_at": client.START_DATE.isoformat()}]
        fleet = [{"event_id": "fleet-first", "occurred_at": client.START_DATE.isoformat()},
                 {"event_id": "fleet-outside", "occurred_at": (client.START_DATE + client.timedelta(days=5)).isoformat()}]
        delivered = []
        with patch.object(sys, "argv", ["generator", "--mode", "push", "--days", "5"]), \
                patch.object(client, "generate_dataset", return_value=(telemetry, [], {})), \
                patch.object(client, "fleet_events", return_value=fleet), \
                patch.object(client, "post_event_with_retry", side_effect=lambda url, event, *args: (delivered.append(event) or (200, False, 1))), \
                patch.object(client.time, "sleep"), contextlib.redirect_stdout(io.StringIO()):
            client.main()
        self.assertEqual({"tel", "fleet-first"}, {e["event_id"] for e in delivered})
        with patch.object(sys, "argv", ["generator", "--mode", "push", "--telemetry-only"]), \
                patch.object(client, "generate_dataset", return_value=(telemetry, [], {})), \
                patch.object(client, "post_event_with_retry", return_value=(503, False, 5)):
            with self.assertRaises(SystemExit) as failure:
                client.main()
        self.assertIn("not acknowledged", str(failure.exception))


if __name__ == "__main__":
    unittest.main()
