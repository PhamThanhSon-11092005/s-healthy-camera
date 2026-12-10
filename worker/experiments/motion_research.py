"""Causal, view-tolerant offline fall candidates. No live I/O or biometrics."""
from collections import deque
from dataclasses import dataclass, field
from math import dist

import numpy as np


TORSO = (11, 12, 23, 24)
JOINTS = (*TORSO, 0, 13, 14, 25, 26, 27, 28)
LIMBS = ((11, 23, 25), (12, 24, 26), (23, 25, 27), (24, 26, 28))


def midpoint(a, b):
    return (a + b) / 2


@dataclass
class Body:
    ts: float
    joints: dict
    center: np.ndarray
    scale: float
    axis: np.ndarray
    confidence: float

    @classmethod
    def from_points(cls, ts, points):
        selected = {k: np.asarray(points[str(k)][:2], dtype=np.float64) for k in JOINTS
                    if str(k) in points and points[str(k)][2] >= (.48 if k in TORSO else .42)}
        if not all(k in selected for k in TORSO):
            return None
        top, bottom = (midpoint(selected[a], selected[b]) for a, b in ((11, 12), (23, 24)))
        scale = max(np.linalg.norm(top - bottom), .70 * dist(selected[11], selected[12]),
                    .70 * dist(selected[23], selected[24]))
        if scale < .025:
            return None
        return cls(ts, selected, midpoint(top, bottom), scale, bottom - top,
                   min(points[str(k)][2] for k in TORSO))


@dataclass
class MotionTrack:
    id: int
    history: deque = field(default_factory=deque)
    hit: bool = False
    low_since: float | None = None

    @property
    def last(self):
        return self.history[-1]

    def append(self, item):
        self.history.append(item)
        while item.ts - self.history[0].ts > 1.30:
            self.history.popleft()


class MotionTracker:
    """Mutual best with bounded prediction and an explicit ambiguity reset."""

    def __init__(self):
        self.tracks = []
        self.serial = 0
        self.previous = None

    def reset(self):
        self.tracks.clear()
        self.previous = None

    @staticmethod
    def cost(track, item):
        last = track.last
        age = item.ts - last.ts
        scale = max(last.scale, item.scale)
        change = abs(np.log(item.scale / last.scale))
        if age > .32 or change > .68:
            return float("inf")
        velocity = np.zeros(2)
        if len(track.history) >= 2:
            earlier = track.history[-2]
            step = last.ts - earlier.ts
            if 0 < step <= .13:
                velocity = (last.center - earlier.center) / step
                velocity *= min(1., 3.5 * scale / max(.001, np.linalg.norm(velocity)))
        predicted = last.center + velocity * min(.12, age)
        common = last.joints.keys() & item.joints.keys()
        residual = np.median([dist(last.joints[k] - last.center, item.joints[k] - item.center)
                              for k in common]) / scale
        cost = dist(predicted, item.center) / scale + .36 * change + .29 * residual
        if age > .14 and (cost > .55 or dist(last.center, item.center) > scale):
            return float("inf")
        return cost if cost <= 1.15 else float("inf")

    @staticmethod
    def unambiguous(costs):
        ranked = sorted((cost, idx) for idx, cost in enumerate(costs) if np.isfinite(cost))
        if not ranked or (len(ranked) > 1 and ranked[1][0] - ranked[0][0] < .23):
            return None
        return ranked[0][1]

    def update(self, ts, bodies, frozen=False):
        if frozen or (self.previous is not None and not 0 < ts - self.previous <= .55):
            self.reset()
        self.previous = ts
        self.tracks = [t for t in self.tracks if ts - t.last.ts <= .32]
        costs = [[self.cost(track, body) for body in bodies] for track in self.tracks]
        output = []
        blocked = set()
        for index, item in enumerate(bodies):
            scores = [row[index] for row in costs]
            old = self.unambiguous(scores)
            crowded = any(dist(item.center, other.center) < .65 * max(item.scale, other.scale)
                          for j, other in enumerate(bodies) if j != index)
            if old is not None and not crowded and self.unambiguous(costs[old]) == index:
                match = self.tracks[old]
            else:
                blocked.update(t.id for t, score in zip(self.tracks, scores) if np.isfinite(score))
                self.serial += 1
                match = MotionTrack(self.serial)
            match.append(item)
            output.append(match)
        active = {t.id for t in output}
        self.tracks = [t for t in self.tracks if t.id not in active | blocked] + output
        return output


def angle_cos(a, b):
    return float(np.dot(a, b) / max(1e-8, np.linalg.norm(a) * np.linalg.norm(b)))


def shape(body):
    torso = max(.001, np.linalg.norm(body.axis))
    shoulder = dist(body.joints[11], body.joints[12])
    pelvis = dist(body.joints[23], body.joints[24])
    geometry = [min(3, torso / body.scale), shoulder / body.scale, pelvis / body.scale]
    for a, b, c in LIMBS:
        present = all(k in body.joints for k in (a, b, c))
        geometry.extend([float(present),
                         angle_cos(body.joints[a] - body.joints[b], body.joints[c] - body.joints[b]) if present else 0.])
    return geometry


def feature_vector(history):
    current = history[-1]
    if len(history) < 4 or current.ts - history[0].ts < .42:
        return None
    last_gap = current.ts - history[-2].ts
    if not 0 < last_gap <= .16:
        return None
    wanted = current.ts - .54
    previous = min(history, key=lambda item: abs(item.ts - wanted))
    if abs(previous.ts - wanted) > .18:
        return None
    recent = [item for item in history if current.ts - item.ts <= .28]
    if len(recent) < 3 or recent[-1].ts - recent[0].ts < .12:
        return None
    scale = float(np.median([item.scale for item in history]))
    gap = max(b.ts - a.ts for a, b in zip(history, list(history)[1:]))
    motion = dist(previous.center, current.center) / scale
    rotation = 1. - angle_cos(current.axis, previous.axis)
    contraction = abs(np.log(current.scale / previous.scale))
    speed = [dist(b.center, a.center) / scale / (b.ts - a.ts) for a, b in zip(history, list(history)[1:])]
    settling = dist(recent[0].center, current.center) / scale / (recent[-1].ts - recent[0].ts)
    impulse = min(10., np.percentile(speed, 85))
    # These are observed changes between actual detections. A mask or a gap
    # can disqualify evidence but cannot independently produce a fall signal.
    gate = (gap <= .20 and motion >= .36 and (rotation >= .13 or contraction >= .20)
            and impulse >= 1.05 and settling < 3.0)
    features = [*shape(current), *shape(previous), motion, rotation, contraction,
                min(10., settling), impulse, gap, current.confidence,
                len(current.joints) / len(JOINTS), len(previous.joints) / len(JOINTS)]
    return np.asarray(features, dtype=np.float32), bool(gate)


def windows(trace):
    tracker = MotionTracker()
    result = []
    for frame in trace["frames"]:
        ts = frame["t"]
        bodies = [body for points in frame["pose"] if (body := Body.from_points(ts, points)) is not None]
        for track in tracker.update(ts, bodies, frame["state"] == "FROZEN"):
            features = feature_vector(track.history)
            if features is not None:
                result.append((ts, track.id, *features))
    return result
