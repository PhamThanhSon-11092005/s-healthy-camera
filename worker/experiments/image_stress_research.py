"""Measure synthetic image perturbations on paired, frozen independent clips."""
import argparse
import hashlib
import json
from pathlib import Path
from types import SimpleNamespace
import sys
from unittest.mock import patch

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pose_research
from evaluate_motion_research import metrics, rows_with_votes, score, sha, sources
from motion_research import windows


def transform(frame, kind):
    if kind == "dim":
        return cv2.convertScaleAbs(frame, alpha=.38)
    if kind == "roll":
        height, width = frame.shape[:2]
        affine = cv2.getRotationMatrix2D((width / 2, height / 2), 15, 1.)
        return cv2.warpAffine(frame, affine, (width, height), borderMode=cv2.BORDER_CONSTANT)
    return frame


def run(args):
    seal = pose_research.load_json(args.model_dir / "sealed.json")
    assert seal["code"] == sources(args)
    assert seal["independentManifest"] == sha(args.manifest) and seal["weights"] == sha(args.pose)
    assert seal["forest"] == sha(args.model_dir / "motion-forest.xml") and seal["config"] == sha(args.config)
    pool = [r for r in pose_research.load_json(args.manifest) if r["dataset"] == "CAUCAFall-v5"]
    subjects = sorted({r["subject"] for r in pool})[:3]
    rows = []
    for person in subjects:
        for label in (True, False):
            choices = [r for r in pool if r["subject"] == person and r["fall"] == label]
            rows.append(min(choices, key=lambda r: hashlib.sha256(("paired-stress/" + r["id"]).encode()).digest()))
    config = pose_research.Config(**pose_research.load_json(args.config))
    from_stream = pose_research.frames
    model = cv2.ml.RTrees_load(str(args.model_dir / "motion-forest.xml"))
    original_results = {r["id"]: r for r in pose_research.load_json(
        args.model_dir / "independent-results.json")["clips"]}
    report = {}
    for variant in ("original", "dim", "roll"):
        def vidframes(row):
            for ts, frame in from_stream(row):
                yield ts, transform(frame, variant)
        traces = []
        with patch.object(pose_research, "frames", vidframes):
            for row in rows:
                trace = pose_research.video_trace(row, args.pose, config)
                # The sealed feature extractor consumes the serialized pose format.
                for frame in trace["frames"]:
                    frame["pose"] = [{str(k): item for k, item in pose.items()} for pose in frame["pose"]]
                values = [[t, track, gate, vector.tolist()] for t, track, vector, gate in windows(trace)]
                missing = float(np.mean([not f["pose"] for f in trace["frames"]]))
                traces.append((row, {"baseline": trace["alerts"], "values": values, "poseLostRatio": missing,
                                     "duration": trace["frames"][-1]["t"], "fps": len(trace["frames"]) / trace["wallSeconds"]}))
                print(variant, row["id"], round(missing, 3), flush=True)
        scored = score(list(rows_with_votes(traces, model)), seal["thresholds"])
        if variant == "original":
            for row in scored:
                assert all(row[family]["alarms"] == original_results[row["id"]][family]["alarms"]
                           for family in ("baseline", *seal["thresholds"])), row["id"]
        report[variant] = {"metrics": {key: metrics(scored, key) for key in ("baseline", *seal["thresholds"])},
                           "clips": scored, "meanClipPoseLostRatio": float(np.mean([t["poseLostRatio"] for _, t in traces]))}
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("pose", "manifest", "model-dir", "config", "output"):
        parser.add_argument("--" + name, required=True, type=Path)
    run(parser.parse_args())
