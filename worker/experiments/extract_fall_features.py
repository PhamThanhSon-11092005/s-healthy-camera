"""Instrument the existing Analyzer without changing live processing or sending events."""
import argparse
from collections import deque
from itertools import islice
import json
from math import dist
from pathlib import Path
import sys
import time
from unittest.mock import patch
from zipfile import ZipFile
import csv

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import monitor_video
from monitor_rules import Config, JOINTS


def timestamps(path):
    with open(path, encoding="utf-8-sig") as stream:
        times = [(int(row[0]), float(row[1]) / 1000) for row in csv.reader(stream)]
    if [n for n, _ in times] != list(range(1, len(times) + 1)) or any(
            b[1] <= a[1] for a, b in zip(times, times[1:])):
        raise ValueError("Invalid synchronization indexes or timestamps")
    return times


def frames(row):
    source = Path(row["file"])
    if not row["sync"]:
        yield from monitor_video.read_video_frames(source, None)
        return
    times = timestamps(row["sync"])
    if row["rgb"]:
        with ZipFile(source) as archive:
            paths = {monitor_video.image_number(name): name for name in archive.namelist()
                     if Path(name).suffix.lower() in {".png", ".jpg", ".jpeg"}}
            for index, ts in times:
                image = cv2.imdecode(np.frombuffer(archive.read(paths[index]), np.uint8), cv2.IMREAD_COLOR)
                if image is None:
                    raise ValueError("Synchronized RGB image did not decode")
                yield ts, image
        return
    count = 0
    for decoded, image in monitor_video.read_video_frames(source, 30):
        if count >= len(times) or abs(decoded - times[count][1]) > .09:
            raise ValueError("Video and RGB synchronization do not align")
        yield times[count][1], image
        count += 1
    if count != len(times):
        raise ValueError("Video did not cover the labeled time interval")


def geometry(pose):
    points = np.asarray(list(pose.joints.values()))
    span_x, span_y = np.ptp(points, axis=0)
    spread = span_x / max(.02, span_y)
    knee_gap = abs(pose.knee[1] - pose.hip[1]) / pose.scale if pose.knee else 0
    return (pose.angle / 90, min(3, pose.leg_gap()), min(4, spread), min(3, knee_gap),
            pose.ankle is not None, pose.knee is not None, len(pose.joints) / len(JOINTS))


def vector(history):
    now, pose, current_motion = history[-1]
    if len(history) < 4 or now - history[0][0] < .24:
        return None
    median_scale = float(np.median([p.scale for _, p, _ in history]))
    durations = [now - stamp for stamp, _, _ in history] 
    max_hip = max((pose.hip[1] - earlier.hip[1]) / median_scale for _, earlier, _ in history)
    max_shoulder = max((pose.shoulder[1] - earlier.shoulder[1]) / median_scale for _, earlier, _ in history)
    max_shift = max(dist(pose.hip, earlier.hip) / median_scale for _, earlier, _ in history)
    current = geometry(pose)
    features = [*current, max_hip, max_shoulder, max_shift, pose.scale / median_scale,
                min(8, current_motion), float(np.median([min(8, m) for _, _, m in history])),
                durations[0], max(a - b for a, b in zip(durations, durations[1:]))]
    for offset in (.25, .50, .85):
        delta, (_, previous, motion) = min(
            zip(durations, history), key=lambda item: abs(item[0] - offset))
        if abs(delta - offset) > .13:
            features.extend([0.] * 8)
            continue
        features.extend([1., (pose.hip[1] - previous.hip[1]) / median_scale,
                         (pose.shoulder[1] - previous.shoulder[1]) / median_scale,
                         dist(pose.hip, previous.hip) / median_scale, (pose.angle - previous.angle) / 90,
                         pose.scale / previous.scale, min(4, geometry(previous)[2]), min(8, motion)])
    # A positive decision requires observed translation or descent and an
    # observed low-body shape. Track gaps and pose-confidence scores alone cannot fire.
    eligible = ((max_hip >= .24 and max_shoulder >= .23) or max_shift >= .68) and (
        (current[0] >= .58 and (current[2] >= .64 or current[1] <= 1.4))
        or (pose.scale / median_scale <= .77 and current[1] <= .85))
    return [round(float(n), 5) for n in features], bool(eligible)


def extract(row, model, config):
    basic = []
    windows = []
    events = []
    history = deque()
    raw = []
    current = None
    track_numbers = {}
    sequence_start = time.perf_counter()
    cpu_start = time.process_time()
    processed_seconds = []
    first_extract = None
    old_make_pose = monitor_video.make_pose

    def observe_landmarks(landmarks, ratio):
        raw.append([round(float(min(landmarks[k].visibility, landmarks[k].presence)), 4) for k in JOINTS])
        return old_make_pose(landmarks, ratio)

    with (monitor_video.Analyzer(model, config, max_people=1) as analyzer,
          patch.object(monitor_video, "make_pose", observe_landmarks)):
        for ts, image in frames(row):
            raw.clear()
            start = time.perf_counter()
            entries, output, state = analyzer.step(ts, image)
            processed_seconds.append(time.perf_counter() - start)
            record = {"t": ts, "state": state, "q": raw[0][:] if raw else None,
                      "luma": round(float(cv2.cvtColor(image[::16, ::16], cv2.COLOR_BGR2GRAY).mean()), 1)}
            for event in output:
                events.append({"kind": event.kind, "t": event.ts})
            if entries:
                track, _ = entries[0]
                pose = track.pose
                ratio = image.shape[1] / image.shape[0]
                if current != track.id or (history and ts - history[-1][0] > .24):
                    history.clear()
                    current = track.id
                history.append((ts, pose, track.motion))
                while ts - history[0][0] > 1.05:
                    history.popleft()
                episode = track_numbers.setdefault(track.id, len(track_numbers) + 1)
                x1, y1, x2, y2 = config.zone
                support = [(ts - a[0], (pose.hip[1] - a[1]) / a[3], (pose.shoulder[1] - a[2]) / a[3],
                            min(pose.hip[1], pose.shoulder[1]) >= a[4] - .60 * a[3]) for a in track.history
                           if 0 < ts - a[0] <= config.fall_window]
                record.update({"track": episode, "joints": sorted(pose.joints), "scale": round(pose.scale, 5),
                               "angle": round(pose.angle, 2), "leg": round(min(pose.leg_gap(), 9), 3),
                               "hipX": round(pose.hip[0] / ratio, 4), "hipY": round(pose.hip[1], 4),
                               "motion": round(track.motion, 3),
                               "inZone": x1 <= pose.hip[0] / ratio <= x2 and y1 <= pose.hip[1] <= y2,
                               "uprightAnchors": len(track.history), "heldLowSince": track.low_since,
                               "drop": round(track.drop, 4), "validSupport": sum(item[3] for item in support),
                               "measuredDescent": sum(item[1] >= max(config.fall_drop, config.fall_speed * item[0])
                                                      and item[2] >= config.shoulder_drop_ratio *
                                                      max(config.fall_drop, config.fall_speed * item[0])
                                                      for item in support)})
                if first_extract is None or ts - first_extract >= .055:
                    result = vector(history)
                    if result is not None:
                        features, eligible = result
                        windows.append({"t": ts, "track": episode, "values": features, "eligible": eligible})
                        first_extract = ts
            else:
                history.clear()
                current = None
            basic.append(record)
    if not basic:
        raise ValueError("No decoded frames")
    return {"id": row["id"], "frames": basic, "windows": windows, "baseline": events,
            "wallSeconds": time.perf_counter() - sequence_start, "cpuSeconds": time.process_time() - cpu_start,
            "poseStepMs": [round(float(n) * 1000, 3) for n in np.percentile(processed_seconds, [50, 95, 99])]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--model", required=True, type=Path)
    parser.add_argument("--config", required=True, type=Path)
    parser.add_argument("--partition", nargs="+", required=True)
    parser.add_argument("--shard", default="0/1", help="Zero-based index divided by number of shards")
    args = parser.parse_args()
    index, total = (int(n) for n in args.shard.split("/"))
    if not 0 <= index < total:
        parser.error("Invalid shard")
    config = Config(**json.loads(args.config.read_bytes()))
    rows = [row for row in json.loads(args.manifest.read_bytes()) if row["partition"] in args.partition]
    args.output.mkdir(parents=True, exist_ok=True)
    for row in islice(rows, index, None, total):
        out = args.output / (row["id"].replace("/", "_") + ".json")
        if out.exists():
            continue
        try:
            result = extract(row, args.model, config)
        except (OSError, ValueError, KeyError, cv2.error) as error:
            result = {"id": row["id"], "error": str(error)}
        out.write_text(json.dumps(result, separators=(",", ":")) + "\n", encoding="utf-8")
        print(row["id"], result.get("error") or (len(result["frames"]), len(result["windows"])), flush=True)


if __name__ == "__main__":
    main()
