"""Compare the live association and a causal pose linker using labeled trajectories."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
from types import SimpleNamespace
import sys
import time

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from pose_research import Config, monitor_video
from motion_research import Body, MotionTracker


class Baseline:
    def __init__(self):
        self.tracker = monitor_video.Tracker(Config())

    def update(self, t, candidates, frozen=False):
        if frozen:
            self.tracker.reset()
        poses, indexes = [], []
        for i, points in enumerate(candidates):
            raw = [SimpleNamespace(x=points[str(k)][0], y=points[str(k)][1],
                                   visibility=points[str(k)][2], presence=points[str(k)][2]) for k in range(33)]
            if (pose := monitor_video.make_pose(raw, 1)):
                poses.append(pose)
                indexes.append(i)
        tracks = self.tracker.associate(poses, t)
        accepted = []
        for i, track, pose in zip(indexes, tracks, poses):
            sample, _ = track.observe(pose, t, 1.)
            if sample is not None:
                accepted.append((i, track.id))
        self.tracker.tracks = [track for track in tracks if any(key == track.id for _, key in accepted)]
        return accepted


class Motion:
    def __init__(self):
        self.tracker = MotionTracker()

    def update(self, t, candidates, frozen=False):
        mapped = [(i, body) for i, points in enumerate(candidates)
                  if (body := Body.from_points(t, points)) is not None]
        tracks = self.tracker.update(t, [body for _, body in mapped], frozen)
        return [(i, track.id) for (i, _), track in zip(mapped, tracks)]


def body(x, y, scale, lean=0):
    template = {0: (0, -.48), 11: (-.22, -.31), 12: (.22, -.31), 13: (-.39, -.10), 14: (.39, -.10),
                23: (-.15, .03), 24: (.15, .03), 25: (-.19, .35), 26: (.19, .35),
                27: (-.20, .64), 28: (.20, .64)}
    return {str(k): [x + scale * (dx + lean * dy), y + scale * dy, 1.] if k in template else [0., 0., 0.]
            for k in range(33) for dx, dy in [template.get(k, (0., 0.))]}


def synthetic(kind):
    for i in range(120):
        t = i / 30
        if kind == "motion-cross":
            a = body(.17 + .0054 * i, .45, .29)
            b = body(.82 - .0054 * i, .50, .25, .22)
        else:
            a = body(.22 + .0019 * i, .43, .27, .08)
            b = body(.73 - .0014 * i, .49, .22, .20)
        sample = [(a, "A"), (b, "B")]
        if kind == "occlusion" and 45 <= i < 50:
            sample = []
        if kind == "occlusion" and 68 <= i < 74:
            sample = [(a, "A")]
        if kind == "ambiguous-reappear" and 48 <= i < 57:
            sample = []
        if kind == "ambiguous-reappear" and i >= 57:
            sample = [(a, "new-A"), (b, "new-B")]
        if kind == "interruption" and i > 64:
            t += 1.1
        if kind == "interruption" and i == 65:
            yield t, sample, True
        else:
            yield t, sample[::-1] if i % 4 == 0 else sample, False


def panels(data):
    for f in data["frames"]:
        labels = []
        for points in f["pose"]:
            center = np.mean([points[str(k)][0] for k in (11, 12, 23, 24)]) / f["aspect"]
            labels.append((points, "left" if center < .5 else "right"))
        yield f["t"], labels, f["state"] == "FROZEN"


def score(tracker, frames):
    labels = defaultdict(set)
    tracks = defaultdict(set)
    last_track = {}
    id_switches = assigned = ambiguous = 0
    elapsed = []
    for ts, data, frozen in frames:
        candidates = [x[0] for x in data]
        start = time.perf_counter_ns()
        matched = tracker.update(ts, candidates, frozen)
        elapsed.append((time.perf_counter_ns() - start) / 1000)
        for i, identity in matched:
            actor = data[i][1]
            if actor in last_track and last_track[actor] != identity:
                id_switches += 1
            last_track[actor] = identity
            tracks[identity].add(actor)
            labels[actor].add(identity)
            assigned += 1
        for actor in {label for _, label in data}:
            ambiguous += sum(label == actor for _, label in data) > 1
    return {"assigned": assigned, "fragments": {p: len(t) for p, t in labels.items()},
            "idSwitches": id_switches, "mixedIdentityTracks": sum(len(k) > 1 for k in tracks.values()),
            "ambiguousPanelLabels": ambiguous, "p95Micros": float(np.percentile(elapsed, 95))}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--trace", type=Path, required=True)
    cli.add_argument("--output", type=Path, required=True)
    args = cli.parse_args()
    cases = {case: list(synthetic(case)) for case in ("steady", "motion-cross", "occlusion", "ambiguous-reappear", "interruption")}
    cases["two-panel-video"] = list(panels(json.loads(args.trace.read_bytes())))
    report = {case: {typ.__name__: score(typ(), frames) for typ in (Baseline, Motion)} for case, frames in cases.items()}
    args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report))


if __name__ == "__main__":
    main()
