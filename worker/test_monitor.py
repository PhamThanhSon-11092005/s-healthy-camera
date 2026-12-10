from dataclasses import replace
from math import radians, sin, cos
from pathlib import Path
import subprocess
import sys
import sqlite3
from tempfile import gettempdir
from types import SimpleNamespace
from unittest import TestCase, main
from unittest.mock import MagicMock, Mock, patch
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import urlopen
from uuid import uuid4

from integrations.monitor_api import HlsMediaClock, LocalMedia, MonitorApi, match_face_boxes
from monitor import monitor_source, publish_pending, read_camera
from integrations.monitor_outbox import EventOutbox, OutboxFull, OVERDUE_SECONDS
from monitor_rules import Config, Pose, Tracker, upper_body_points
from monitor_video import Analyzer, LatestRtspFrames


class RtspMonitorTest(TestCase):
    def test_lease_only_accepts_loopback_rtsp_for_its_camera(self):
        camera = uuid4()
        api = MonitorApi("http://127.0.0.1:8080", camera, "k" * 32)
        lease = uuid4()
        playlist = f"{api.path}/leases/{lease}/hls/index.m3u8"
        base = f"rtsp://shealthy-monitor:{'a' * 64}@127.0.0.1:8554"
        valid = f"{base}/camera-{camera}"
        with patch.object(api, "request", return_value={"id": lease, "playlist": playlist}) as request:
            self.assertEqual(api.renew(), playlist)
            self.assertIsNone(api.rtsp_url)
            request.return_value["rtspUrl"] = valid
            self.assertEqual(api.renew(), playlist)
            self.assertEqual(api.rtsp_url, valid)
            for source in (valid.replace("127.0.0.1", "192.0.2.1"), f"{base}/camera-{uuid4()}",
                           valid + "?query", valid.replace(":8554/", ":65536/")):
                with self.subTest(source=source):
                    request.return_value["rtspUrl"] = source
                    with self.assertRaisesRegex(ValueError, "Unexpected internal RTSP source"):
                        api.renew()
                    self.assertIsNone(api.rtsp_url)

    def test_slow_analysis_reads_only_the_latest_decoded_frame(self):
        stream = Mock()
        stream.read.side_effect = [(True, "older"), (True, "latest"), (False, None)]
        stream.get.side_effect = [100, 200]
        with patch("monitor_video.capture", return_value=stream), LatestRtspFrames("internal") as frames:
            frames.reader.join(timeout=1)
            self.assertEqual(frames.read(), (True, "latest"))
            self.assertEqual(frames.pts, 200)
            self.assertEqual(frames.read(), (False, None))
        stream.release.assert_called_once()

    def test_hls_is_used_when_rtsp_cannot_open(self):
        api = Mock(rtsp_url="internal")
        analyzer, pending, stream = Mock(), Mock(), Mock()
        config, relay = Config(), MagicMock()
        with (patch("monitor_video.LatestRtspFrames", side_effect=OSError),
              patch("monitor.LocalMedia", return_value=relay),
              patch("monitor_video.capture", return_value=stream),
              patch("monitor.read_camera", return_value=False) as read):
            self.assertFalse(monitor_source(api, analyzer, config, "playlist", pending, False))
        read.assert_called_once_with(api, analyzer, stream, config, relay.clock, pending, False)
        stream.release.assert_called_once()

    def test_event_is_sent_with_rtsp_frame_receipt_time_before_telemetry(self):
        frame, event = Mock(), Mock()
        stream = Mock(pts=1250, received_at=100, received_wall=1000)
        stream.read.side_effect = [(True, frame), (False, None)]
        analyzer = Mock(visible_poses=[(None, {0: (0.3, 0.4)})])
        analyzer.step.return_value = ([], [event], "OBSERVED")
        api, pending = Mock(), Mock()
        with patch("monitor.publish_pending", return_value=True) as deliver:
            api.attach_mock(deliver, "deliver")
            self.assertFalse(read_camera(api, analyzer, stream, Config(), None, pending, False))
        analyzer.step.assert_called_once_with(1.25, frame)
        api.event_payload.assert_called_once_with(event, 998.75)
        self.assertEqual([call[0] for call in api.mock_calls], ["event_payload", "deliver", "observe"])
        api.observe.assert_called_once_with("OBSERVED", None, False)


class UpperBodyDisplayTest(TestCase):
    def test_padded_points_are_mapped_back_and_clipped_to_the_original_frame(self):
        landmarks = [SimpleNamespace(x=0.5, y=0.5, visibility=0.0, presence=0.0) for _ in range(33)]
        landmarks[0] = SimpleNamespace(x=0.5, y=0.25, visibility=0.9, presence=0.9)
        landmarks[11] = SimpleNamespace(x=0.4, y=0.46, visibility=0.8, presence=0.8)
        landmarks[12] = SimpleNamespace(x=0.6, y=0.72, visibility=0.8, presence=0.8)
        landmarks[19] = SimpleNamespace(x=0.3, y=0.49, visibility=0.8, presence=0.8)
        landmarks[31] = SimpleNamespace(x=0.5, y=0.55, visibility=0.8, presence=0.8)
        points = upper_body_points(landmarks, 1.0, height_scale=1.5)
        self.assertEqual(set(points), {0, 11, 19})
        self.assertAlmostEqual(points[11][1], 0.69)

    def test_cropped_body_can_be_displayed_without_starting_an_alert_track(self):
        import numpy as np

        landmarks = [SimpleNamespace(x=0.5, y=0.5, visibility=0.0, presence=0.0) for _ in range(33)]
        landmarks[0] = SimpleNamespace(x=0.5, y=0.25, visibility=0.9, presence=0.9)
        landmarks[11] = SimpleNamespace(x=0.4, y=0.4, visibility=0.8, presence=0.8)
        landmarks[12] = SimpleNamespace(x=0.6, y=0.4, visibility=0.8, presence=0.8)
        identify = Mock()
        with Analyzer(Path("unused.task"), Config(), max_people=1, identify=identify) as analyzer:
            analyzer.model = Mock()
            analyzer.model.detect_for_video.return_value = SimpleNamespace(pose_landmarks=[])
            analyzer.upper_body_model = Mock()
            analyzer.upper_body_model.detect.return_value = SimpleNamespace(pose_landmarks=[landmarks])
            frame = np.zeros((32, 32, 3), dtype=np.uint8)
            rows, events, state = analyzer.step(0.0, frame)
            self.assertEqual((rows, events, state), ([], [], "NO_RELIABLE_POSE"))
            self.assertEqual([(profile, set(points)) for profile, points in analyzer.visible_poses],
                             [(None, {0, 11, 12})])
            identify.assert_not_called()
            self.assertEqual(analyzer.step(0.1, frame)[2], "REPEATED_FRAME")
            self.assertEqual(analyzer.visible_poses, [])

    def test_partial_points_are_sent_to_the_viewer_when_the_camera_is_synchronized(self):
        frame = SimpleNamespace(shape=(480, 640, 3))
        stream = Mock()
        stream.read.side_effect = [(True, frame), (False, None)]
        stream.get.return_value = 1000
        analyzer = Mock()
        analyzer.step.return_value = ([], [], "NO_RELIABLE_POSE")
        analyzer.visible_poses = [(None, {0: (0.64, 0.27), 11: (0.48, 0.60)})]
        media_clock = Mock()
        media_clock.epoch.return_value = 100.0
        api, pending = Mock(), Mock()
        read_camera(api, analyzer, stream, Config(), media_clock, pending, retry=False)
        api.observe.assert_called_once_with("OBSERVED", {"mediaTimeMs": 100000, "poses": [{
            "profileId": None, "points": [{"index": 0, "x": 0.48, "y": 0.27}, {"index": 11, "x": 0.36, "y": 0.60}],
        }]}, True)
        pending.enqueue.assert_called_once_with([])


def pose(y=0.43, angle=0, x=0.57, ankle_y=None, head=None):
    theta = radians(angle)
    shoulder = (x - 0.18 * sin(theta), y - 0.18 * cos(theta))
    hip = (x, y)
    ankle = (x + 0.26 * sin(theta), ankle_y if ankle_y is not None else y + 0.29 * cos(theta))
    knee = tuple((a + b) / 2 for a, b in zip(hip, ankle))
    return Pose(dict(zip((11, 23, 25, 27), (shoulder, hip, knee, ankle))), shoulder, hip, head, angle, 0.18, ankle)


class RulesTest(TestCase):
    def setUp(self):
        self.config = Config(still_seconds=1.2, still_motion=0.32)
        self.tracker = Tracker(self.config)
        self.time = 0
        self.events = []

    def step(self, *poses):
        self.time += 0.1
        tracks = self.tracker.associate(poses, self.time)
        for track, observed in zip(tracks, poses):
            _, event = track.observe(observed, self.time, 1.33)
            if event:
                self.events.append(event)
        return tracks

    def stand(self):
        for _ in range(5):
            self.step(pose())

    def fall(self):
        self.stand()
        for y, angle in [(0.46, 25), (0.50, 43), (0.60, 54), (0.70, 72), (0.76, 86)]:
            self.step(pose(y, angle))

    def hold(self, frames=23):
        for _ in range(frames):
            self.step(pose(0.76, 86))

    def test_fall_and_immobility_one_episode(self):
        self.fall()
        self.hold(50)
        self.assertEqual([item.kind for item in self.events], ["FALL", "IMMOBILITY"])
        self.assertEqual(self.events[1].previous_event_id, self.events[0].event_id)
        self.assertEqual(self.events[1].track_id, self.events[0].track_id)
        self.assertGreater(self.events[0].evidence["hipDropTorso"], self.config.fall_drop)
        self.assertLessEqual(self.events[0].evidence["samples"][-1]["seconds"], 0)

    def test_quick_sit(self):
        self.stand()
        for y in (0.51, 0.62, 0.74):
            self.step(pose(y, 20, ankle_y=0.91))
        for _ in range(24):
            self.step(pose(0.74, 20, ankle_y=0.91))
        self.assertEqual(self.events, [])

    def test_bend_and_pick_up(self):
        self.stand()
        for y, angle in [(0.47, 30), (0.50, 60), (0.51, 80), (0.51, 83), (0.50, 64), (0.47, 35)]:
            self.step(pose(y, angle, ankle_y=0.90))
        self.stand()
        self.assertFalse(self.events)

    def test_squat_and_person_already_lying_do_not_trigger_a_fall(self):
        self.stand()
        for y in (0.51, 0.62, 0.74, 0.62, 0.51, 0.43):
            self.step(pose(y, 33, ankle_y=0.91))
        self.step()
        self.hold()
        self.assertNotIn("FALL", [event.kind for event in self.events])

    def test_descent_toward_camera_uses_shoulder_drop_and_shortened_torso(self):
        self.stand()

        def frontal(y, scale, ankle_y):
            observed = pose(y, 10, ankle_y=ankle_y)
            shoulder = (observed.shoulder[0], y - scale)
            return replace(observed, shoulder=shoulder, scale=scale, joints={**observed.joints, 11: shoulder})

        for y, scale, ankle_y in [(0.49, 0.17, 0.78), (0.55, 0.16, 0.77),
                                 (0.62, 0.13, 0.75), (0.70, 0.12, 0.74)]:
            self.step(frontal(y, scale, ankle_y))
        for _ in range(6):
            self.step(frontal(0.71, 0.12, 0.75))
        self.assertEqual([item.kind for item in self.events], ["FALL"])

    def test_deliberate_lying_then_still_emits_only_immobility(self):
        self.stand()
        for i in range(1, 41):
            self.step(pose(0.43 + 0.33 * i / 40, 86 * i / 40))
        self.hold()
        self.assertEqual([item.kind for item in self.events], ["IMMOBILITY"])

    def test_lying_with_periodic_movement(self):
        for i in range(40):
            self.step(pose(0.76, 86, x=0.57 + 0.06 * (i % 2)))
        self.assertFalse(self.events)

    def test_occlusion_and_timestamp_gap_drop_timer_and_identity(self):
        track = self.step(pose(0.76, 86))[0]
        track.face("test-person")
        track.face("test-person")
        self.hold(9)
        self.step()
        visible = self.step(pose(0.76, 86))[0]
        self.assertIsNone(visible.profile_id)
        self.assertNotEqual(track.id, visible.id)
        self.hold(9)
        self.time += 2
        after_gap = self.step(pose(0.76, 86))[0]
        self.assertNotEqual(after_gap.id, visible.id)
        self.hold(9)
        self.assertFalse(self.events)

    def test_short_occlusion_keeps_only_measured_descent(self):
        self.fall()
        previous = self.tracker.tracks[0]
        previous.face("known")
        previous.face("known")
        self.assertFalse(self.events)
        self.step()
        visible = self.step(pose(0.76, 86))[0]
        self.assertIsNone(visible.profile_id)
        self.assertNotEqual(previous.id, visible.id)
        self.assertFalse(self.events)
        self.hold(5)
        self.assertEqual([event.kind for event in self.events], ["FALL"])
        self.assertIsNone(self.events[0].profile_id)

    def test_occlusion_without_measured_descent_does_not_create_fall(self):
        self.stand()
        self.step()
        self.hold(8)
        self.assertFalse(self.events)

    def test_foreshortened_descent_can_continue_after_single_missing_frame(self):
        self.stand()
        pitch = pose(0.50, 24)
        shoulder = (pitch.hip[0] - 0.024, 0.445)
        self.step(replace(pitch, shoulder=shoulder, scale=0.06, joints={**pitch.joints, 11: shoulder}))
        self.step()
        self.step(pose(0.60, 75))
        self.step(pose(0.70, 80))
        self.hold(8)
        self.assertIn("FALL", [event.kind for event in self.events])

    def test_sideways_flexion_above_support_level_does_not_create_fall(self):
        self.stand()
        for y, angle in [(0.48, 24), (0.55, 45), (0.61, 65), (0.64, 66)]:
            self.step(pose(y, angle, ankle_y=0.72))
        for _ in range(8):
            self.step(pose(0.64, 66, ankle_y=0.64))
        self.assertNotIn("FALL", [event.kind for event in self.events])

    def test_long_or_ambiguous_occlusion_discards_descent(self):
        for scenario in ("long gap", "second person"):
            with self.subTest(scenario=scenario):
                self.setUp()
                self.fall()
                self.step()
                if scenario == "long gap":
                    self.step()
                    self.step()
                    self.step()
                else:
                    self.step(pose(0.76, 86), pose(x=0.93))
                self.hold(8)
                self.assertFalse(self.events)

    def test_crossing_people_clear_binding_and_ambiguous_face_is_rejected(self):
        left, right = self.step(pose(x=0.37), pose(x=0.82))
        for _ in range(2):
            left.face("A")
            right.face("B")
        same_left, same_right = self.step(pose(x=0.43), pose(x=0.75))
        self.assertEqual((same_left.profile_id, same_right.profile_id), ("A", "B"))
        near_left = pose(x=0.56, head=(0.56, 0.24))
        near_right = pose(x=0.60, head=(0.60, 0.24))
        merged = self.step(near_left, near_right)
        self.assertTrue(all(track.profile_id is None for track in merged))
        one_face = {"box": [0.39, 0.19, 0.1, 0.11], "descriptor": [0.1] * 128}
        matches, ambiguous = match_face_boxes([one_face], [near_left, near_right], 1.33)
        self.assertEqual(matches, [])
        self.assertEqual(ambiguous, {0, 1})
        matches, ambiguous = match_face_boxes([one_face], [near_left, replace(near_right, head=None)], 1.33)
        self.assertEqual(len(matches), 1)
        self.assertEqual(ambiguous, set())

    def test_different_recognized_person_starts_a_new_episode(self):
        self.fall()
        self.hold(8)
        track = self.tracker.tracks[0]
        track.face("first")
        track.face("first")
        previous = track.id
        self.assertIsNotNone(track.fall_event)
        track.face("second")
        self.assertNotEqual(track.id, previous)
        self.assertIsNone(track.profile_id)
        self.assertIsNone(track.fall_event)
        self.assertIsNone(track.still_since)
        track.face("second")
        self.assertEqual(track.profile_id, "second")

    def test_transient_face_miss_keeps_identity_until_limit(self):
        track = self.step(pose())[0]
        track.face("person-1")
        track.face("person-1")
        self.assertEqual(track.profile_id, "person-1")
        track.miss_face(limit=3)
        track.miss_face(limit=3)
        self.assertEqual(track.profile_id, "person-1")
        track.miss_face(limit=3)
        self.assertIsNone(track.profile_id)


class OutboxTest(TestCase):
    def setUp(self):
        self.path = Path(gettempdir()) / f"shealthy-outbox-{uuid4()}.sqlite3"
        self.addCleanup(self.path.unlink, missing_ok=True)
        self.now = 100_000
        self.payload = {"eventId": "a", "kind": "FALL", "occurredAt": "2026-01-01T01:02:03+00:00"}

    def open(self, camera="camera-a"):
        return EventOutbox(self.path, "http://127.0.0.1:8080", camera, now=lambda: self.now)

    def test_restart_preserves_identity_and_timestamp_after_lost_response(self):
        received = []

        class Backend:
            def publish_payload(self, body):
                received.append(body)
                if len(received) == 1:
                    raise OSError("Lost response")
                return {"alertId": "a", "duplicate": True}

        with self.open() as pending:
            pending.enqueue([self.payload, self.payload])
            self.assertEqual(pending.pending_count(), 1)
            self.assertFalse(publish_pending(Backend(), pending))
        with self.open() as recovered:
            self.assertTrue(publish_pending(Backend(), recovered))
            self.assertEqual(recovered.pending_count(), 0)
        self.assertEqual(received, [{**self.payload, "historyOnly": False}, {**self.payload, "historyOnly": True}])

    def test_process_exit_after_commit_keeps_unattempted_event(self):
        code = (
            "import os, sys; from pathlib import Path; from integrations.monitor_outbox import EventOutbox; "
            "queue = EventOutbox(Path(sys.argv[1]), 'http://127.0.0.1:8080', 'camera-a'); "
            "queue.enqueue([{'eventId': 'committed'}]); os._exit(0)"
        )
        subprocess.run([sys.executable, "-B", "-c", code, str(self.path)],
                       cwd=Path(__file__).resolve().parent, check=True, timeout=10)
        with self.open("camera-b") as other:
            self.assertIsNone(other.begin_delivery())
        with self.open() as recovered:
            self.assertEqual(recovered.begin_delivery(), {"eventId": "committed", "historyOnly": True})

    def test_age_and_capacity_preserve_original_rows(self):
        with self.open() as pending, patch("integrations.monitor_outbox.MAX_EVENTS", 1):
            pending.enqueue([self.payload])
            with self.assertRaises(OutboxFull):
                pending.enqueue([{**self.payload, "eventId": "another"}])
            self.assertEqual(pending.pending_count(), 1)
            self.now += OVERDUE_SECONDS + 1
            pending.warn_overdue()
            with self.assertRaises(OutboxFull):
                pending.enqueue([{**self.payload, "eventId": "fresh"}])
            self.assertEqual(pending.begin_delivery()["eventId"], self.payload["eventId"])

    def test_multiple_events_restart_in_order_and_corrupt_row_is_preserved(self):
        with self.open() as pending:
            pending.enqueue([self.payload, {**self.payload, "eventId": "b"}, {**self.payload, "eventId": "c"}])
        with self.open() as recovered:
            first = recovered.begin_delivery()
            self.assertEqual((first["eventId"], first["historyOnly"]), ("a", True))
            recovered.complete("a")
            with recovered.db:
                recovered.db.execute("UPDATE pending_event SET payload='broken' WHERE event_id='b'")
            with self.assertRaisesRegex(ValueError, "original row was retained"):
                recovered.begin_delivery()
            self.assertEqual(recovered.pending_count(), 2)
            self.assertEqual(recovered.db.execute("SELECT payload FROM pending_event WHERE event_id='b'").fetchone()[0],
                             "broken")

    def test_corrupt_database_is_reported_without_replacing_file(self):
        damaged = b"not a SQLite database" * 32
        self.path.write_bytes(damaged)
        with self.assertRaises(sqlite3.DatabaseError):
            self.open()
        self.assertEqual(self.path.read_bytes(), damaged)

    def test_http_status_and_invalid_receipt_keep_queue_or_reject_explicitly(self):
        class Backend:
            def __init__(self, code=None):
                self.code = code

            def publish_payload(self, _):
                if self.code:
                    raise HTTPError("http://127.0.0.1", self.code, "fixture response", {}, None)
                return {"alertId": "unexpected"}

        with self.open() as pending:
            pending.enqueue([self.payload])
            for status in (429, 503, None):
                self.assertFalse(publish_pending(Backend(status), pending))
                self.assertEqual(pending.pending_count(), 1)
            with self.assertRaises(HTTPError):
                publish_pending(Backend(410), pending)
            self.assertEqual(pending.pending_count(), 1)
            self.assertTrue(publish_pending(Backend(400), pending))
            self.assertEqual(pending.pending_count(), 0)


class LocalMediaTest(TestCase):
    def test_relays_only_named_files_under_its_temporary_path(self):
        requests = []

        class Source:
            def read_media(self, path):
                requests.append(path)
                return b"#EXTM3U\n", "application/vnd.apple.mpegurl"

        with LocalMedia(Source(), "/internal/lease/hls/index.m3u8") as playlist:
            with urlopen(playlist, timeout=3) as response:
                self.assertEqual(response.read(), b"#EXTM3U\n")
            origin = urlsplit(playlist)
            with self.assertRaises(HTTPError) as rejected:
                urlopen(f"{origin.scheme}://{origin.netloc}/other/index.m3u8", timeout=3).close()
            self.assertEqual(rejected.exception.code, 404)
            with self.assertRaises(HTTPError) as bad_query:
                urlopen(playlist + "?channel=extra", timeout=3).close()
            self.assertEqual(bad_query.exception.code, 404)
        self.assertEqual(requests, ["/internal/lease/hls/index.m3u8"])

    def test_clock_uses_dated_segment_and_rejects_discontinuity(self):
        clock = HlsMediaClock()
        clock.playlist("#EXTM3U\n#EXT-X-PROGRAM-DATE-TIME:2026-11-28T00:00:00Z\n"
                       "#EXTINF:1.5,\nsegment1.mp4\n#EXTINF:1,\nsegment2.mp4\n")
        clock.segment("init.mp4")
        self.assertIsNone(clock.epoch())
        clock.segment("segment2.mp4")
        self.assertAlmostEqual(clock.epoch(), 1795824001.5)
        clock.playlist("#EXTM3U\n#EXT-X-DISCONTINUITY\n")
        self.assertIsNone(clock.epoch())


if __name__ == "__main__":
    main()

