"""Summarize confidence, coordinates, temporal consistency and runtime using identical inputs."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import sys

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from pose_research import distribution, load_json


def photos(rows):
    result = {}
    groups = {"byVariant/" + v: [r for r in rows if r["variant"] == v] for v in ("original", "dim", "roll")}
    groups.update({"original/" + s: [r for r in rows if r["variant"] == "original" and r["scale"] == s]
                   for s in ("small", "medium", "large")})
    groups.update({"original/" + name: [{**r, "joints": [p for p in r["joints"] if p["visibility"] == flag]}
                                       for r in rows if r["variant"] == "original"]
                   for name, flag in (("occluded", 1), ("visible", 2))})
    for name, data in groups.items():
        points = [p for r in data for p in r["joints"]]
        valid = [p for p in points if (p["confidence"] or 0) >= .48]
        result[name] = {"images": len(data), "personsDetected": sum(r["detected"] for r in data), "labeled": len(points),
                        "valid": len(valid), "missingRatio": 1 - len(valid) / len(points),
                        "pck20": sum(p["normalizedError"] <= .2 for p in valid) / len(points),
                        "errorPxP50P95P99": distribution([p["errorPx"] for p in valid]),
                        "confidenceP50P95P99": distribution([p["confidence"] for p in points if p["confidence"] is not None]),
                        "inferenceMsP50P95P99": distribution([r["ms"] for r in data])}
    return result


def torso_motion(frames):
    observations = []
    for f in frames:
        if not f["pose"] or any(f["pose"][0][str(i)][2] < .48 for i in (11, 12, 23, 24)):
            observations.append(None)
        else:
            pts = np.asarray([f["pose"][0][str(i)][:2] for i in (11, 12, 23, 24)])
            observations.append((f["t"], pts.mean(axis=0), np.linalg.norm(pts[:2].mean(axis=0) - pts[2:].mean(axis=0))))
    jitter = []
    for a, b, c in zip(observations, observations[1:], observations[2:]):
        if a and b and c and 0 < b[0] - a[0] < .10 and 0 < c[0] - b[0] < .10:
            fraction = (b[0] - a[0]) / (c[0] - a[0])
            expected = a[1] + fraction * (c[1] - a[1])
            jitter.append(float(np.linalg.norm(b[1] - expected) / max(.025, b[2])))
    return distribution(jitter)


def videos(rows):
    total = sum(len(r["frames"]) for r in rows)
    residuals = [r["residual"][1] for r in rows if r["residual"]]
    # Confidence and motion residual are descriptive proxies for in-video quality.
    return {"clips": len(rows), "frames": total,
            "fps": total / sum(r["wallSeconds"] for r in rows),
            "cpuSecondsPerWallSecond": sum(r["cpuSeconds"] for r in rows) / sum(r["wallSeconds"] for r in rows),
            "peakWorkingSetMiB": max(r["peakWorkingSetMiB"] for r in rows),
            "detectedPoseFrames": sum(bool(f["pose"]) for r in rows for f in r["frames"]),
            "reliablePoseFrames": sum(bool(f["tracks"]) for r in rows for f in r["frames"]),
            "twoPoseFrames": sum(len(f["pose"]) >= 2 for r in rows for f in r["frames"]),
            "medianClipStepP95Ms": float(np.median([r["poseStepMs"][1] for r in rows])),
            "medianClipTorsoResidualP95": float(np.median(residuals)) if residuals else None}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--audit", type=Path, required=True)
    args = parser.parse_args()
    evidence, runtime = args.audit / "evidence", args.audit / "runtime"
    manifest = load_json(evidence / "pose-benchmark-manifest.json")
    result = {}
    for model in ("lite", "full", "heavy"):
        static = load_json(evidence / f"pose-{model}-photos.json")
        clips = []
        by_dataset = defaultdict(list)
        for r in manifest:
            p = (runtime / f"pose-{model}" / (r["id"].replace("/", "_") + ".json"))
            item = load_json(p)
            if "error" in item:
                raise ValueError(item["error"])
            item["residual"] = torso_motion(item["frames"])
            clips.append(item)
            by_dataset["panels" if r.get("twoPanel") else r["camera"]].append(item)
        result[model] = dict(weightsSha256=static["modelSha256"], stills=photos(static["frames"]),
                             video=videos(clips), byView={name: videos(items) for name, items in by_dataset.items()})
    (evidence / "pose-benchmark.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
