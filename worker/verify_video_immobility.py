"""Exercise FALL followed by IMMOBILITY with a deliberately extended UR RGB pose."""
import argparse
from pathlib import Path

import cv2

from monitor_rules import Config
from monitor_video import Analyzer, read_image_frames


def verify(archive, sync, model):
    events = []
    last = None
    with Analyzer(model, Config(low_hold=0.16, still_seconds=1.2), max_people=1) as analyzer:
        for timestamp, frame in read_image_frames(archive, sync, None):
            if timestamp > 2.55:
                break
            _, detected, _ = analyzer.step(timestamp, frame)
            events.extend(detected)
            last = timestamp, frame
        if last is None:
            raise AssertionError("No reference frame in fall-02")
        timestamp, frame = last
        for n in range(1, 76):
            # Alternate pixel-level intensity to represent a live stationary pose, separate from the freeze test.
            changed = cv2.add(frame, (1, 1, 1, 0)) if n % 2 else cv2.subtract(frame, (1, 1, 1, 0))
            _, detected, _ = analyzer.step(timestamp + n / 30, changed)
            events.extend(detected)
    if [event.kind for event in events] != ["FALL", "IMMOBILITY"] or events[1].previous_event_id != events[0].event_id:
        raise AssertionError([(event.kind, event.ts) for event in events])
    print(f"PASS extended RGB sequence: {[(event.kind, round(event.ts, 3)) for event in events]}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("sync", type=Path)
    parser.add_argument("model", type=Path)
    args = parser.parse_args()
    verify(args.archive, args.sync, args.model)

