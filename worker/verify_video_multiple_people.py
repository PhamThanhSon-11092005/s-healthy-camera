"""Exercise multiple pose tracks using two adjacent crops of UR RGB footage."""
import argparse
from pathlib import Path

import cv2

from monitor_rules import Config
from monitor_video import Analyzer, read_image_frames


def verify(archive, sync, model):
    dual = 0
    stable_track_pairs = 0
    previous = set()
    with Analyzer(model, Config(), max_people=4) as analyzer:
        for timestamp, frame in read_image_frames(archive, sync, None):
            if timestamp < 0.4:
                continue
            if timestamp > 2.5:
                break
            height, width = frame.shape[:2]
            crop = frame[:, width // 5:width * 4 // 5]
            side_by_side = cv2.hconcat([crop, cv2.flip(crop, 1)])
            rows, events, _ = analyzer.step(timestamp, side_by_side)
            if events or any(track.profile_id is not None for track, _ in rows):
                raise AssertionError("Unexpected alert or identity")
            active = {track.id for track, _ in rows}
            if len(active) >= 2:
                dual += 1
                stable_track_pairs += len(previous & active) >= 2
            previous = active
    if stable_track_pairs < 3:
        raise AssertionError((dual, stable_track_pairs))
    print(f"PASS multiple poses: {dual} frames with two tracks, {stable_track_pairs} consecutive pairs", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("sync", type=Path)
    parser.add_argument("model", type=Path)
    args = parser.parse_args()
    verify(args.archive, args.sync, args.model)

