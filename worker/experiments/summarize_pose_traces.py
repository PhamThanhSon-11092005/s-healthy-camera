"""Summarize observed gate failures, quality and timing by clip and view."""
import argparse
from collections import Counter
from dataclasses import asdict
import json
from pathlib import Path
import sys

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from monitor_rules import Config


JOINTS = ("leftShoulder", "rightShoulder", "leftHip", "rightHip",
          "leftKnee", "rightKnee", "leftAnkle", "rightAnkle")


def describe(values):
    return dict(zip(("p10", "p50", "p90"), [round(float(x), 4) for x in np.percentile(values, [10, 50, 90])])) if values else None


def clip_summary(row, trace, config):
    frames = trace["frames"]
    onset = row["onset"]
    regional = [f for f in frames if not row["fall"] or onset is None or f["t"] >= onset - .2]
    poses = [f for f in regional if "track" in f]
    complete = [f for f in poses if f["inZone"] and f["measuredDescent"] and f["validSupport"]
                and f["angle"] >= config["lying_angle"] and f["leg"] < 1.6]
    gate_counts = {"postOnsetFrames": len(regional), "reliablePose": len(poses),
                   "insideConfiguredZone": sum(f["inZone"] for f in poses),
                   "withUprightAnchor": sum(bool(f["uprightAnchors"]) for f in poses),
                   "ankleVisible": sum(any(k in f["joints"] for k in (27, 28)) for f in poses),
                   "sideLowByAngleAndLeg": sum(f["angle"] >= config["lying_angle"] and f["leg"] < 1.6 for f in poses),
                   "measuredDescent": sum(bool(f["measuredDescent"]) for f in poses),
                   "withDescentAndFloorSupport": len(complete),
                   "withPositiveDropState": sum(f["drop"] > 0 for f in poses),
                   "lowHeld": sum(f["heldLowSince"] is not None and
                                  f["t"] - f["heldLowSince"] >= config["low_hold"] for f in poses)}
    quality = [[f["q"][i] for f in regional if f["q"] is not None] for i in range(len(JOINTS))]
    scale = describe([f["scale"] for f in poses])
    return {"id": row["id"], "camera": row["camera"], "dataset": row["dataset"], "fall": row["fall"],
            "hit": any(e["kind"] == "FALL" for e in trace["baseline"]),
            "onset": onset, "lighting": row.get("lighting"),
            "landmarkConfidenceMedian": {k: describe(q)["p50"] if q else None for k, q in zip(JOINTS, quality)},
            "validLandmarkFractions": {k: round(sum(v >= .48 for v in q) / len(q), 4) if q else None
                                       for k, q in zip(JOINTS, quality)},
            "scaleImageHeight": scale, "ankleVisibility": gate_counts["ankleVisible"] / max(1, len(poses)),
            "luma0to255": describe([f["luma"] for f in regional]),
            "angleDeg": describe([f["angle"] for f in poses]), "motionPerTorsoSec": describe([f["motion"] for f in poses]),
            "frames": len(frames), "states": dict(Counter(f["state"] for f in frames)),
            "trackStarts": len({f["track"] for f in frames if "track" in f}),
            "gates": gate_counts, "fps": len(frames) / trace["wallSeconds"], "poseStepMs": trace["poseStepMs"],
            "cpuSeconds": trace["cpuSeconds"], "wallSeconds": trace["wallSeconds"]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--traces", type=Path, required=True)
    parser.add_argument("--config", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    results, unavailable = [], []
    config = asdict(Config(**json.loads(args.config.read_bytes())))
    for row in json.loads(args.manifest.read_bytes()):
        item = args.traces / (row["id"].replace("/", "_") + ".json")
        if not item.is_file():
            unavailable.append({"id": row["id"], "reason": "Missing trace"})
            continue
        trace = json.loads(item.read_bytes())
        if "error" in trace:
            unavailable.append({"id": row["id"], "reason": trace["error"]})
        else:
            results.append(clip_summary(row, trace, config))
    args.output.write_text(json.dumps({"clips": results, "unavailable": unavailable}, indent=2) + "\n", encoding="utf-8")
    print(f"{len(results)} summarized, {len(unavailable)} unavailable.")


if __name__ == "__main__":
    main()
