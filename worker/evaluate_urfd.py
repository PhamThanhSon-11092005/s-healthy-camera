"""Evaluate Camera 0 RGB sequences through the same Analyzer as monitor.py live."""

import argparse
from dataclasses import asdict
import hashlib
import json
from pathlib import Path
import re

from monitor_rules import Config
from monitor_video import Analyzer, read_image_frames, reference_marker


def evaluate_clip(dataset, clip, model, config, labels):
    source = dataset / f"{clip}-cam0-rgb.zip"
    if not source.is_file():
        source = source.with_suffix("")
    sync = dataset / f"{clip}-data.csv"
    if not source.exists() or not sync.is_file():
        raise ValueError(f"Missing Camera 0 RGB or timestamp file for {clip}")
    falls, frames = [], 0
    with Analyzer(model, config, max_people=1) as analyzer:
        for timestamp, image in read_image_frames(source, sync, None):
            _, events, _ = analyzer.step(timestamp, image)
            frames += 1
            falls.extend(event.ts for event in events if event.kind == "FALL")
    expected = clip.startswith("fall-")
    reference = None
    if expected and labels and labels.is_file():
        try:
            reference = reference_marker(labels, sync, clip)
        except (KeyError, ValueError):
            pass
    return {"clip": clip, "expectedFall": expected, "frames": frames, "detections": falls,
            "reference": reference, "firstLatencySeconds": round(falls[0] - reference, 3) if falls and reference is not None else None}


def summarize(clips):
    return {"sequences": len(clips),
            "detectedFalls": sum(item["expectedFall"] and bool(item["detections"]) for item in clips),
            "missedFalls": sum(item["expectedFall"] and not item["detections"] for item in clips),
            "falseAlarmSequences": sum(not item["expectedFall"] and bool(item["detections"]) for item in clips),
            "extraAlertsWithinSequence": sum(max(0, len(item["detections"]) - 1) for item in clips),
            "latenciesSeconds": [item["firstLatencySeconds"] for item in clips if item["firstLatencySeconds"] is not None],
            "clips": clips}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dataset", required=True, type=Path)
    parser.add_argument("--model", required=True, type=Path)
    parser.add_argument("--config", required=True, type=Path)
    parser.add_argument("--calibration", required=True, nargs="+")
    parser.add_argument("--evaluation", required=True, nargs="+")
    parser.add_argument("--labels", type=Path, help="Defaults to urfall-cam0-falls.csv in the dataset")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    clips = args.calibration + args.evaluation
    if len(set(clips)) != len(clips) or any(not re.fullmatch(r"(?:fall|adl)-\d{2}", name) for name in clips):
        parser.error("Use distinct URFD sequence names in calibration and evaluation")
    raw_config = args.config.read_bytes()
    config = Config(**json.loads(raw_config))
    labels = args.labels or args.dataset / "urfall-cam0-falls.csv"
    report = {"splitUnit": "sequence", "reference": "first Camera 0 transitional label (0)",
              "configSha256": hashlib.sha256(raw_config).hexdigest(), "config": asdict(config),
              "modelSha256": hashlib.sha256(args.model.read_bytes()).hexdigest()}
    for name in ("calibration", "evaluation"):
        report[name] = summarize([evaluate_clip(args.dataset, clip, args.model, config, labels)
                                  for clip in getattr(args, name)])
    output = json.dumps(report, indent=2) + "\n"
    if args.output:
        args.output.write_text(output, encoding="utf-8")
    print(output, end="")


if __name__ == "__main__":
    main()
