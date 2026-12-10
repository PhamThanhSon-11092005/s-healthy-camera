"""A reproducible interruption test on UR Fall cam0 RGB data."""
import argparse
from collections import Counter
from pathlib import Path

import numpy as np

from monitor_rules import Config
from monitor_video import Analyzer, read_image_frames


def verify(archive, sync, model):
    # These interventions cover the annotated transition in fall-01.
    start, end = 3.20, 4.37
    for scenario, expected in (
        ("blackout", "NO_RELIABLE_POSE"),
        ("freeze", "FROZEN"),
        ("occlusion", "NO_RELIABLE_POSE"),
        ("missing_frames", "NO_RELIABLE_POSE"),
    ):
        breakdown = Counter()
        previous = None
        events = []
        with Analyzer(model, Config(low_hold=0.16, still_seconds=1.2), max_people=1) as analyzer:
            for ts, frame in read_image_frames(archive, sync, None):
                if start <= ts <= end:
                    if scenario == "missing_frames":
                        analyzer.reset()
                        breakdown["NO_RELIABLE_POSE"] += 1
                        continue
                    if scenario == "blackout":
                        frame = np.zeros_like(frame)
                    elif scenario == "freeze":
                        frame = previous
                    else:
                        height, width = frame.shape[:2]
                        frame[height // 3:, width // 8:width * 4 // 5] = 0
                else:
                    previous = frame
                _, found, state = analyzer.step(ts, frame)
                events.extend(found)
                breakdown[state] += 1
        if events or breakdown[expected] == 0:
            raise AssertionError((scenario, dict(breakdown), [event.kind for event in events]))
        print(f"PASS {scenario}: {dict(breakdown)}, no event", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("sync", type=Path)
    parser.add_argument("model", type=Path)
    args = parser.parse_args()
    verify(args.archive, args.sync, args.model)

