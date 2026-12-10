"""Run the offline experiment or monitor one configured camera in the background."""
import argparse
from collections import Counter
from dataclasses import asdict
import csv
import json
import os
from pathlib import Path
import sqlite3
import time
from urllib.error import HTTPError
from uuid import UUID
from zipfile import BadZipFile

from integrations.monitor_api import FaceBridge, LocalMedia, MonitorApi
from integrations.monitor_outbox import EventOutbox
from monitor_rules import Config


def setup_cli():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    analyze = commands.add_parser("analyze", help="Read a video, numbered folder or UR RGB zip")
    analyze.add_argument("input", type=Path)
    analyze.add_argument("--sync", type=Path)
    analyze.add_argument("--fps", type=float, help="Known constant rate when source has no timestamps")
    analyze.add_argument("--output", type=Path, required=True, help="Prefix for .mp4, .csv, and .json")
    analyze.add_argument("--reference", type=float, action="append", default=[])
    analyze.add_argument("--ur-labels", type=Path, help="Optional UR cam0 depth feature labels CSV")
    analyze.add_argument("--replay", action="store_true", help="Publish detections to the explicit demo camera")
    analyze.add_argument("--preview-fps", type=int, default=30, choices=(15, 24, 25, 30))
    live = commands.add_parser("live", help="Read the scoped MediaMTX source while monitoring is enabled")
    for cmd in (analyze, live):
        cmd.add_argument("--model", type=Path, required=True)
        cmd.add_argument("--config", type=Path, help="JSON overrides for detection thresholds")
        cmd.add_argument("--api", default=os.environ.get("MONITOR_BACKEND_URL", "http://127.0.0.1:8080"))
        cmd.add_argument("--camera", type=UUID, default=os.environ.get("MONITOR_CAMERA_ID"))
        cmd.add_argument("--max-people", type=int, choices=range(1, 9), default=4)
    live.add_argument("--face-page", help="Local /monitor-face.html using the existing face-api model")
    live.add_argument("--chromium", help="Path to an installed Chromium or Chrome executable")
    live.add_argument("--outbox", type=Path, default=os.environ.get("MONITOR_OUTBOX_PATH", ".shealthy-worker/events.sqlite3"),
                      help="Local SQLite file for unsent AI events (MONITOR_OUTBOX_PATH)")
    return parser


def api_for(args):
    if args.camera is None:
        raise ValueError("Set MONITOR_CAMERA_ID or pass --camera.")
    return MonitorApi(args.api, args.camera, os.environ.get("MONITOR_KEY"))


def offline(args, config):
    from monitor_video import Analyzer, Preview, read_image_frames, read_video_frames, reference_marker
    if args.fps is not None and args.fps <= 0:
        raise ValueError("--fps must be positive")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    manual = list(args.reference)
    if args.ur_labels:
        if not args.sync:
            raise ValueError("--ur-labels requires --sync")
        clip = args.input.name.split("-cam")[0]
        manual.append(reference_marker(args.ur_labels, args.sync, clip))
    if args.input.is_dir() or args.input.suffix.lower() == ".zip":
        if not args.sync and not args.fps:
            raise ValueError("Numbered images require --sync or --fps.")
        frames = read_image_frames(args.input, args.sync, args.fps)
    else:
        if args.sync:
            raise ValueError("Use --sync with numbered images.")
        frames = read_video_frames(args.input, args.fps)
    preview = Preview(args.output.with_suffix(".mp4"), args.preview_fps, manual)
    events, counts = [], Counter()
    first = last = None
    try:
        with Analyzer(args.model, config, args.max_people) as analyzer:
            with args.output.with_suffix(".csv").open("w", newline="", encoding="utf-8") as signals:
                writer = csv.writer(signals)
                writer.writerow(("seconds", "state", "track_id", "hip_y_percent_down", "torso_deg_from_vertical",
                                 "motion_torso_per_second"))
                for ts, frame in frames:
                    if first is None:
                        first = ts
                    last = ts
                    rows, found, state = analyzer.step(ts, frame)
                    counts[state] += 1
                    events.extend(found)
                    preview.write(frame, ts, rows, events, state)
                    for track, sample in rows:
                        writer.writerow((ts, state, track.id, sample.hip_percent, sample.angle, sample.motion))
                    if not rows:
                        writer.writerow((ts, state, "", "", "", ""))
    finally:
        preview.close()
    if last is None:
        raise ValueError("The input contains no decodable frames.")
    report = {"source": args.input.name, "firstSeconds": first, "lastSeconds": last,
              "referenceSeconds": manual, "config": asdict(config), "frames": dict(counts),
              "events": [asdict(event) for event in events]}
    path = args.output.with_suffix(".json")
    path.write_text(json.dumps(report, indent=2), encoding="utf-8")
    if args.replay:
        api = api_for(args)
        api.renew(replay=True)
        try:
            epoch = time.time() - last - 1
            report["receipts"] = [api.publish(event, epoch) for event in events]
            path.write_text(json.dumps(report, indent=2), encoding="utf-8")
        finally:
            api.release()
    print(json.dumps({"output": str(path), "frames": dict(counts),
                      "detections": [(event.kind, event.ts) for event in events]}), flush=True)


def live(args, config):
    # Suppress FFmpeg/OpenCV diagnostics that can print authenticated source URLs.
    os.environ["OPENCV_FFMPEG_LOGLEVEL"] = "-8"
    os.environ["OPENCV_LOG_LEVEL"] = "SILENT"
    from monitor_video import Analyzer

    api = api_for(args)
    bridge = None
    if args.face_page:
        try:
            bridge = FaceBridge(args.face_page, args.chromium, api)
        except Exception:
            print("Face detector unavailable at startup. Continuing with pose-only monitoring.", flush=True)
    try:
        with (EventOutbox(args.outbox, api.base, args.camera) as pending,
              Analyzer(args.model, config, args.max_people, bridge.identify if bridge else None) as analyzer):
            pending.warn_overdue()
            print(f"Monitor outbox: {pending.pending_count()} event(s) awaiting delivery.", flush=True)
            while True:
                resync = False
                try:
                    playlist = api.renew()
                    print("Monitoring lease active.", flush=True)
                    retry = not publish_pending(api, pending)
                    api.observe("CONNECTING")
                    resync = monitor_source(api, analyzer, config, playlist, pending, retry)
                    if not resync:
                        api.observe("SOURCE_UNAVAILABLE")
                except HTTPError as error:
                    if error.code in {401, 403, 404}:
                        raise
                    print(f"Monitoring interrupted (HTTP {error.code}).", flush=True)
                    resync = False
                except OSError:
                    print("Camera or backend temporarily unavailable.", flush=True)
                    if api.lease:
                        api.observe("SOURCE_UNAVAILABLE")
                    resync = False
                finally:
                    analyzer.reset()
                    api.release()
                time.sleep(0.2 if resync else 3)
    finally:
        if bridge:
            bridge.close()


def monitor_source(api, analyzer, config, playlist, pending, retry):
    from monitor_video import LatestRtspFrames, capture

    if api.rtsp_url:
        try:
            stream = LatestRtspFrames(api.rtsp_url)
        except OSError:
            print("Internal RTSP unavailable. Trying HLS.", flush=True)
        else:
            with stream:
                print("Monitoring transport: RTSP", flush=True)
                resync = read_camera(api, analyzer, stream, config, None, pending, retry)
            if stream.frames_read:
                return resync
    if not playlist:
        raise OSError("No internal camera source is available")
    relay = LocalMedia(api, playlist)
    with relay as local_url:
        stream = capture(local_url)
        try:
            print("Monitoring transport: HLS fallback", flush=True)
            return read_camera(api, analyzer, stream, config, relay.clock, pending, retry)
        finally:
            stream.release()


def read_camera(api, analyzer, stream, config, media_clock, pending, retry):
    import cv2
    epoch = prior = prior_arrival = None
    last_state = None
    renew = time.monotonic() + 8
    publish_after = time.monotonic() + 2 if retry else 0
    telemetry_after = 0
    origin = None
    while True:
        if time.monotonic() >= renew:
            api.renew()
            renew = time.monotonic() + 8
        ok, frame = stream.read()
        if not ok:
            break
        if media_clock is None:
            ts = stream.pts / 1000
            arrival = stream.received_at
            epoch = stream.received_wall - ts
            delivery_gap = config.max_gap
        else:
            ts = stream.get(cv2.CAP_PROP_POS_MSEC) / 1000
            arrival = time.monotonic()
            # HLS delivers bursts of contiguous frames and waits for the next segment.
            delivery_gap = max(3, 4 * config.max_gap)
        if prior is not None and ts <= prior:
            return True
        if prior is not None and arrival - prior_arrival > delivery_gap:
            analyzer.reset()
            if media_clock is not None:
                epoch = None
        prior, prior_arrival = ts, arrival
        if epoch is None:
            epoch = time.time() - ts
        if origin is None:
            origin = ts
        _, events, state = analyzer.step(ts, frame)
        if state == "NO_RELIABLE_POSE" and analyzer.visible_poses:
            state = "OBSERVED"
        media_epoch = media_clock.epoch() if media_clock is not None else None
        event_epoch = media_epoch - origin if media_epoch is not None else epoch
        pending.enqueue([api.event_payload(event, event_epoch) for event in events])
        if (events or publish_after) and arrival >= publish_after:
            publish_after = 0 if publish_pending(api, pending) else time.monotonic() + 2
        changed = state != last_state
        if changed:
            print(f"Observation state: {state}", flush=True)
            last_state = state
        if changed or arrival >= telemetry_after:
            synchronized = media_epoch is not None
            pose_frame = None
            if synchronized and analyzer.visible_poses:
                ratio = frame.shape[1] / frame.shape[0]
                poses = [{"profileId": profile_id, "points": [{"index": index, "x": round(x / ratio, 5), "y": round(y, 5)}
                                      for index, (x, y) in joints.items()
                                      if 0 <= x / ratio <= 1 and 0 <= y <= 1]}
                         for profile_id, joints in analyzer.visible_poses]
                poses = [pose for pose in poses if pose["points"]]
                if poses:
                    pose_frame = {"mediaTimeMs": round((media_epoch + ts - origin) * 1000), "poses": poses}
            api.observe(state, pose_frame, synchronized)
            telemetry_after = arrival + (0.2 if synchronized else 3)
    return False


def publish_pending(api, pending):
    pending.warn_overdue()
    while (payload := pending.begin_delivery()) is not None:
        try:
            receipt = api.publish_payload(payload)
        except HTTPError as error:
            if error.code in {401, 403, 410}:
                raise
            if error.code >= 500 or error.code in {408, 429}:
                print(f"Monitor outbox: delivery deferred (HTTP {error.code}).", flush=True)
                return False
            print(f"Monitor outbox: rejected event {payload['eventId']} (HTTP {error.code}).", flush=True)
        except (OSError, json.JSONDecodeError):
            print("Monitor outbox: delivery deferred (connection unavailable).", flush=True)
            return False
        else:
            expected = payload.get("previousEventId") or payload["eventId"]
            if not isinstance(receipt, dict) or receipt.get("alertId") != expected:
                print("Monitor outbox: delivery deferred (invalid backend receipt).", flush=True)
                return False
            print(f"{payload['kind']} {receipt['alertId']}", flush=True)
        pending.complete(payload["eventId"])
    return True


def main():
    parser = setup_cli()
    args = parser.parse_args()
    try:
        config = Config(**json.loads(args.config.read_text(encoding="utf-8-sig"))) if args.config else Config()
        if args.command == "analyze":
            offline(args, config)
        else:
            live(args, config)
    except KeyboardInterrupt:
        return
    except HTTPError as error:
        parser.exit(1, f"Backend returned HTTP {error.code}.\n")
    except BadZipFile:
        parser.exit(1, "The RGB archive is incomplete or invalid. Download it again or supply the numbered image folder.\n")
    except sqlite3.Error as error:
        parser.exit(1, f"Monitor outbox storage failed ({getattr(error, 'sqlite_errorname', 'SQLite error')}).\n")
    except (OSError, ValueError, KeyError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()

