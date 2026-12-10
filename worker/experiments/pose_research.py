"""Measure Pose Landmarker files and record comparable offline motion observations."""
import argparse
from collections import Counter
import ctypes
from dataclasses import asdict
import hashlib
import json
from math import dist
from pathlib import Path
import sys
import time
from unittest.mock import patch

import cv2
import mediapipe as mp
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from extract_fall_features import Config, frames, monitor_video
from evaluate_landmarks import JOINTS as COCO_JOINTS


def peak_memory_mib():
    import ctypes.wintypes as w

    class Info(ctypes.Structure):
        _fields_ = [("size", w.DWORD), ("faults", w.DWORD), ("peak", ctypes.c_size_t)] + [
            ("counter" + str(i), ctypes.c_size_t) for i in range(7)]

    data = Info()
    data.size = ctypes.sizeof(data)
    handle = ctypes.windll.kernel32.GetCurrentProcess
    handle.restype = w.HANDLE
    get = ctypes.windll.psapi.GetProcessMemoryInfo
    get.argtypes = (w.HANDLE, ctypes.POINTER(Info), w.DWORD)
    if not get(handle(), ctypes.byref(data), data.size):
        raise ctypes.WinError()
    return round(data.peak / (1024**2), 2)


def distribution(values):
    return [round(float(item), 4) for item in np.percentile(values, [50, 95, 99])] if values else None


def load_json(path):
    return json.loads(path.read_bytes())


def image_object(frame):
    return mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(frame, cv2.COLOR_BGR2RGB))


def static_pose(model, manifest, images):
    rows = []
    detector = mp.tasks.vision.PoseLandmarker
    options = mp.tasks.vision.PoseLandmarkerOptions(base_options=mp.tasks.BaseOptions(model_asset_path=str(model)))
    with detector.create_from_options(options) as infer:
        for photo in load_json(manifest):
            image = cv2.imdecode(np.frombuffer((images / photo["file"]).read_bytes(), np.uint8), cv2.IMREAD_COLOR)
            height, width = image.shape[:2]
            for variant in ("original", "dim", "roll"):
                angle = cv2.getRotationMatrix2D((width / 2, height / 2), 20, 1)
                frame = image
                if variant == "dim":
                    frame = cv2.convertScaleAbs(image, alpha=.40)
                if variant == "roll":
                    frame = cv2.warpAffine(image, angle, (width, height), borderMode=cv2.BORDER_CONSTANT)
                start = time.perf_counter()
                result = infer.detect(image_object(frame))
                delay = 1000 * (time.perf_counter() - start)
                detected = result.pose_landmarks[0] if result.pose_landmarks else None
                joints = []
                for target, index in zip(photo["points"], COCO_JOINTS.values()):
                    x, y, visible = target
                    if not visible:
                        continue
                    xy = angle @ np.array([x, y, 1]) if variant == "roll" else (x, y)
                    if not (0 <= xy[0] < width and 0 <= xy[1] < height):
                        continue
                    output = detected[index] if detected else None
                    confidence = min(output.visibility, output.presence) if output else None
                    error = dist(xy, (output.x * width, output.y * height)) if output else None
                    joints.append({"joint": index, "visibility": visible, "confidence": confidence,
                                   "errorPx": error, "normalizedError": error / photo["torsoPixels"] if output else None})
                rows.append({"image": photo["id"], "variant": variant, "scale": photo["scale"],
                             "detected": detected is not None, "joints": joints, "ms": delay})
    return rows


def video_trace(row, model, config):
    observations = []
    alerts = []
    notes = []
    intervals = []
    old_make = monitor_video.make_pose

    def observe(landmarks, ratio):
        notes.append({k: [round(float(landmarks[k].x) * ratio, 6), round(float(landmarks[k].y), 6),
                          round(float(min(landmarks[k].visibility, landmarks[k].presence)), 5)] for k in range(33)})
        return old_make(landmarks, ratio)

    start, cpu = time.perf_counter(), time.process_time()
    with (monitor_video.Analyzer(model, config, max_people=row.get("numPoses", 1)) as analyzer,
          patch.object(monitor_video, "make_pose", observe)):
        for timestamp, frame in frames(row):
            if row.get("maxSeconds") is not None and timestamp > row["maxSeconds"]:
                break
            if row.get("twoPanel"):
                width = frame.shape[1]
                crop = frame[:, width // 5:width * 4 // 5]
                frame = cv2.hconcat([crop, cv2.flip(crop, 1)])
            notes.clear()
            step = time.perf_counter()
            tracks, output, state = analyzer.step(timestamp, frame)
            intervals.append(1000 * (time.perf_counter() - step))
            observations.append({"t": timestamp, "pose": notes[:], "state": state,
                                 "tracks": [track.id for track, _ in tracks],
                                 "aspect": frame.shape[1] / frame.shape[0]})
            alerts.extend(event.ts for event in output if event.kind == "FALL")
    if not observations:
        raise ValueError("No decoded frames")
    return {"id": row["id"], "frames": observations, "alerts": alerts,
            "cpuSeconds": time.process_time() - cpu, "wallSeconds": time.perf_counter() - start,
            "poseStepMs": distribution(intervals), "states": dict(Counter(f["state"] for f in observations))}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=["photos", "traces"])
    cli.add_argument("--model", required=True, type=Path)
    cli.add_argument("--manifest", required=True, type=Path)
    cli.add_argument("--output", required=True, type=Path)
    cli.add_argument("--config", type=Path, default=Path("worker/ur-demo-config.json"))
    cli.add_argument("--images", type=Path)
    cli.add_argument("--split", nargs="+")
    cli.add_argument("--shard", default="0/1")
    args = cli.parse_args()
    config = Config(**load_json(args.config))
    if args.mode == "photos":
        start, cpu = time.perf_counter(), time.process_time()
        rows = static_pose(args.model, args.manifest, args.images)
        info = {"modelSha256": hashlib.sha256(args.model.read_bytes()).hexdigest(),
                "frames": rows, "wallSeconds": time.perf_counter() - start,
                "cpuSeconds": time.process_time() - cpu, "peakWorkingSetMiB": peak_memory_mib()}
        args.output.write_text(json.dumps(info) + "\n", encoding="utf-8")
        return
    start, parts = (int(v) for v in args.shard.split("/"))
    rows = [r for r in load_json(args.manifest) if not args.split or r["partition"] in args.split][start::parts]
    args.output.mkdir(parents=True, exist_ok=True)
    for row in rows:
        path = args.output / (row["id"].replace("/", "_") + ".json")
        if path.exists():
            continue
        try:
            result = video_trace(row, args.model, config)
        except (OSError, ValueError, KeyError, cv2.error) as error:
            result = {"id": row["id"], "error": str(error)}
        result.update(modelSha256=hashlib.sha256(args.model.read_bytes()).hexdigest(),
                      config=asdict(config), peakWorkingSetMiB=peak_memory_mib())
        path.write_text(json.dumps(result, separators=(",", ":")) + "\n", encoding="utf-8")
        print(row["id"], result.get("error") or len(result["frames"]), flush=True)


if __name__ == "__main__":
    main()
