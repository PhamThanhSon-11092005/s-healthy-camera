"""Timestamp-based tracking and rules. Coordinates share an isotropic image scale."""
from collections import deque
from dataclasses import dataclass, field
from math import atan2, degrees, dist
from uuid import uuid4

JOINTS = (11, 12, 23, 24, 25, 26, 27, 28)
DISPLAY_JOINTS = range(33)
UPPER_BODY_ANCHORS = (0, 11, 12, 13, 14, 15, 16)
UPPER_BODY_LINKS = ((0, 11), (0, 12), (11, 12), (11, 13), (12, 14))
BONES = ((11, 12), (23, 24), (11, 23), (12, 24), (23, 25), (24, 26), (25, 27), (26, 28))
SHORT_POSE_GAP = 0.24


@dataclass(frozen=True)
class Config:
    upright_angle: float = 44.0
    lying_angle: float = 62.0
    fall_window: float = 1.25
    fall_drop: float = 0.52
    fall_speed: float = 0.75
    shoulder_drop_ratio: float = 0.25
    low_hold: float = 0.4
    frontal_low_hold: float = 0.30
    still_motion: float = 0.40
    still_seconds: float = 12.0
    recovery_seconds: float = 1.2
    max_gap: float = 0.55
    freeze_after: float = 0.45
    zone: tuple = (0.02, 0.37, 0.98, 0.99)

    def __post_init__(self):
        if not (0 < self.upright_angle < self.lying_angle <= 90
                and 0 < self.low_hold <= 15 and 0 < self.fall_window <= 10
                and 0 < self.fall_drop < 20 and 0 < self.fall_speed < 30
                and 0 < self.shoulder_drop_ratio <= 1
                and 0 < self.frontal_low_hold <= 15
                and 0 < self.max_gap <= 3 and 0 < self.freeze_after <= 3
                and 0 < self.still_motion < 10 and self.freeze_after < self.still_seconds <= 600
                and 0 < self.recovery_seconds <= 15):
            raise ValueError("Invalid monitor thresholds")
        x1, y1, x2, y2 = self.zone
        if not (0 <= x1 < x2 <= 1 and 0 <= y1 < y2 <= 1):
            raise ValueError("zone must be [xmin, ymin, xmax, ymax] in normalized image coordinates")


@dataclass(frozen=True)
class Pose:
    joints: dict
    shoulder: tuple
    hip: tuple
    head: tuple | None
    angle: float
    scale: float
    ankle: tuple | None
    knee: tuple | None = None
    display_joints: dict | None = None

    def leg_gap(self):
        if self.ankle is not None:
            return abs(self.ankle[1] - self.hip[1]) / self.scale
        if self.knee is not None:
            return 1.8 * abs(self.knee[1] - self.hip[1]) / self.scale
        return float("inf")


@dataclass(frozen=True)
class Sample:
    ts: float
    hip_percent: float
    angle: float
    motion: float

    def evidence(self, origin):
        return {"seconds": round(self.ts - origin, 3), "hipPercent": round(self.hip_percent, 3),
                "torsoDegrees": round(self.angle, 3), "motion": round(min(self.motion, 1000), 3)}


@dataclass(frozen=True)
class Detection:
    event_id: str
    track_id: str
    kind: str
    ts: float
    profile_id: str | None
    previous_event_id: str | None
    evidence: dict


@dataclass
class Track:
    pose: Pose
    ts: float
    config: Config
    id: str = field(default_factory=lambda: str(uuid4()))
    profile_id: str | None = None
    identity_candidate: str | None = None
    face_hits: int = 0
    face_misses: int = 0
    history: deque = field(default_factory=deque)
    samples: deque = field(default_factory=lambda: deque(maxlen=240))
    low_since: float | None = None
    still_since: float | None = None
    up_since: float | None = None
    drop: float = 0.0
    frontal_scale: float | None = None
    motion: float = 0.0
    fall_event: str | None = None
    still_event: bool = False

    def face(self, profile_id):
        # A newly visible conflicting or unrecognized face clears the stored association.
        if self.profile_id is not None and profile_id is not None and profile_id != self.profile_id:
            # A different identified person invalidates the body track's prior incident history.
            self.id = str(uuid4())
            self.history.clear()
            self.samples.clear()
            self.low_since = self.still_since = self.up_since = None
            self.drop = self.motion = 0.0
            self.frontal_scale = None
            self.fall_event, self.still_event = None, False
        self.face_misses = 0
        if profile_id != self.profile_id:
            self.profile_id = None
        self.face_hits = self.face_hits + 1 if profile_id is not None and profile_id == self.identity_candidate else 1
        self.identity_candidate = profile_id
        if self.face_hits >= 2:
            self.profile_id = profile_id

    def miss_face(self, limit=3):
        if self.profile_id is None:
            self.identity_candidate = None
            self.face_hits = 0
            self.face_misses = 0
            return
        self.face_misses += 1
        if self.face_misses >= limit:
            self.face(None)

    def observe(self, pose, ts, width_ratio):
        cfg = self.config
        elapsed = ts - self.ts
        if elapsed > 0:
            common = self.pose.joints.keys() & pose.joints.keys()
            if len(common) < 4:
                # The pose did not contain enough of the same joints for continuity.
                return None, None
            scale = max(pose.scale, self.pose.scale)
            speed = sum(dist(pose.joints[k], self.pose.joints[k]) for k in common) / len(common) / scale / elapsed
            alpha = min(1.0, elapsed / 0.22)
            self.motion += alpha * (speed - self.motion)
        self.pose, self.ts = pose, ts

        x, y = pose.hip[0] / width_ratio, pose.hip[1]
        sample = Sample(ts, min(100, max(0, y * 100)), pose.angle, self.motion)
        self.samples.append(sample)
        while self.history and ts - self.history[0][0] > cfg.fall_window:
            self.history.popleft()
        x1, y1, x2, y2 = cfg.zone
        in_zone = x1 <= x <= x2 and y1 <= y <= y2
        side_on_floor = pose.angle >= cfg.lying_angle and pose.leg_gap() < 1.6
        if in_zone:
            self.observe_descent(pose, ts, side_on_floor)
        # Facing toward the camera can keep the projected torso upright as it shortens.
        front_on_floor = self.frontal_scale is not None and self.projected_low(pose, self.frontal_scale)
        lying = in_zone and (side_on_floor or front_on_floor)
        if not lying:
            self.low_since = self.still_since = None
            self.drop = 0.0
            self.frontal_scale = None
        if pose.angle <= cfg.upright_angle and not lying and pose.leg_gap() >= 0.80 and pose.ankle is not None:
            self.history.append((ts, y, pose.shoulder[1], pose.scale, pose.ankle[1]))
            if self.up_since is None:
                self.up_since = ts
            if ts - self.up_since >= cfg.recovery_seconds:
                self.fall_event, self.still_event = None, False
        else:
            self.up_since = None

        if not lying:
            return sample, None
        if self.low_since is None:
            self.low_since = ts
        if elapsed <= 0 or self.motion > cfg.still_motion:
            self.still_since = None
        elif self.still_since is None:
            self.still_since = ts
        low_seconds = ts - self.low_since
        still_seconds = 0.0 if self.still_since is None else ts - self.still_since
        low_hold = cfg.low_hold if side_on_floor else max(cfg.low_hold, cfg.frontal_low_hold)

        kind = None
        previous = None
        if self.drop > 0 and low_seconds >= low_hold and not self.fall_event and not self.still_event:
            kind = "FALL"
        elif still_seconds >= cfg.still_seconds and not self.still_event:
            kind, previous = "IMMOBILITY", self.fall_event
        if kind is None:
            return sample, None
        event_id = str(uuid4())
        if kind == "FALL":
            self.fall_event = event_id
        else:
            self.still_event = True
        recent = [row for row in self.samples if ts - row.ts <= 8]
        stride = max(1, (len(recent) + 158) // 159)
        selected = recent[:-1:stride] + recent[-1:]
        evidence = {"samples": [row.evidence(ts) for row in selected],
                    "hipDropTorso": round(min(self.drop, 100), 3),
                    "lowSeconds": round(min(low_seconds, 600), 3), "stillSeconds": round(min(still_seconds, 600), 3)}
        return sample, Detection(event_id, self.id, kind, ts, self.profile_id, previous, evidence)

    @staticmethod
    def projected_low(pose, upright_scale):
        return pose.ankle is not None and pose.scale <= 0.78 * upright_scale and pose.leg_gap() <= 0.60

    def descent_history_before_gap(self):
        if self.fall_event or self.still_event:
            return ()
        cfg = self.config
        return [sample for sample in self.history if self.has_descent(self.pose, self.ts, sample, cfg)
                or self.foreshortened_descent(sample)]

    def foreshortened_descent(self, upright):
        before, hip_y, shoulder_y, scale, _ = upright
        duration = self.ts - before
        minimum = max(self.config.fall_drop, self.config.fall_speed * duration)
        # A forward pitch can shorten the projected torso before the pelvis
        # completes its descent. Retain the measured anchor until a later frame
        # confirms the full movement.
        return (0 < duration <= self.config.fall_window and self.pose.scale <= 0.65 * scale
                and (self.pose.hip[1] - hip_y) / scale >= 0.5 * minimum
                and (self.pose.shoulder[1] - shoulder_y) / scale >= minimum)

    @staticmethod
    def has_descent(pose, ts, upright, cfg):
        before, hip_y, shoulder_y, scale, _ = upright
        duration = ts - before
        minimum = max(cfg.fall_drop, cfg.fall_speed * duration)
        return (0 < duration <= cfg.fall_window
                and (pose.hip[1] - hip_y) / scale >= minimum
                and (pose.shoulder[1] - shoulder_y) / scale >= minimum * cfg.shoulder_drop_ratio)

    def observe_descent(self, pose, ts, side_on_floor):
        cfg = self.config
        for upright in self.history:
            if not self.has_descent(pose, ts, upright, cfg):
                continue
            _, hip_y, shoulder_y, scale, foot_y = upright
            drop = (pose.hip[1] - hip_y) / scale
            shoulder_drop = (pose.shoulder[1] - shoulder_y) / scale
            frontal = self.projected_low(pose, scale) and shoulder_drop >= 0.8 * drop
            if frontal:
                self.frontal_scale = max(scale, self.frontal_scale or 0)
            near_support_level = min(pose.hip[1], pose.shoulder[1]) >= foot_y - 0.60 * scale
            # Flexion with uncertain lower limbs can look horizontal while the
            # upper body remains well above its measured support level.
            if (side_on_floor and near_support_level) or frontal:
                self.drop = max(self.drop, drop)


def landmark_point(item, width_ratio, confidence, *, height_scale=1.0, margin=0.0):
    y = item.y * height_scale
    if min(item.visibility, item.presence) < confidence:
        return None
    if not (-margin <= item.x <= 1 + margin and -margin <= y <= 1 + margin):
        return None
    return item.x * width_ratio, y


def upper_body_points(landmarks, width_ratio, height_scale=1.0):
    """Visible upper-body points for drawing only, including after a padded image pass."""
    points = {index: point for index in range(23)
              if (point := landmark_point(landmarks[index], width_ratio, 0.30 if index in UPPER_BODY_ANCHORS else 0.48,
                                          height_scale=height_scale)) is not None}
    if any(a in points and b in points and dist(points[a], points[b]) >= 0.035 for a, b in UPPER_BODY_LINKS):
        return points
    return {}


def make_pose(landmarks, width_ratio, confidence=0.48):
    def point(index):
        return landmark_point(landmarks[index], width_ratio, confidence, margin=0.04)

    def middle(index1, index2):
        a, b = joints.get(index1), joints.get(index2)
        return tuple((x + y) / 2 for x, y in zip(a, b)) if a and b else a or b

    joints = {index: p for index in JOINTS if (p := point(index)) is not None}
    display_joints = {**joints, **{index: p for index in DISPLAY_JOINTS if index not in joints and (p := point(index)) is not None}}
    shoulder, hip = middle(11, 12), middle(23, 24)
    if not shoulder or not hip or len(joints) < 4:
        return None
    scale = dist(shoulder, hip)
    if scale < 0.035:
        return None
    angle = degrees(atan2(abs(shoulder[0] - hip[0]), abs(shoulder[1] - hip[1])))
    return Pose(joints, shoulder, hip, point(0), angle, scale, middle(27, 28), middle(25, 26), display_joints)


class Tracker:
    def __init__(self, config):
        self.config = config
        self.tracks = []
        self.interrupted = None

    def reset(self):
        self.tracks.clear()
        self.interrupted = None

    def associate(self, poses, ts):
        if not poses:
            if self.tracks:
                self.interrupted = self.tracks[0] if len(self.tracks) == 1 else None
            self.tracks = []
            if self.interrupted and ts - self.interrupted.ts >= min(SHORT_POSE_GAP, self.config.max_gap):
                self.interrupted = None
            return []

        old = [track for track in self.tracks if 0 < ts - track.ts <= self.config.max_gap]
        costs = [[self._cost(track.pose, pose) for pose in poses] for track in old]

        def unambiguous(scores):
            ranked = sorted((cost, index) for index, cost in enumerate(scores) if cost < 2.35)
            if not ranked or (len(ranked) > 1 and ranked[1][0] - ranked[0][0] < 0.38):
                return None
            return ranked[0][1]

        linked = []
        for index, pose in enumerate(poses):
            match = unambiguous([row[index] for row in costs])
            close_pose = any(other != index and dist(pose.hip, candidate.hip)
                             < 0.85 * max(pose.scale, candidate.scale)
                             for other, candidate in enumerate(poses))
            if match is None or close_pose or unambiguous(costs[match]) != index:
                linked.append(Track(pose, ts, self.config))
            else:
                linked.append(old[match])
        gap_track, self.interrupted = self.interrupted, None
        if gap_track and len(poses) == 1:
            self.restore_descent(gap_track, linked[0], ts)
        self.tracks = linked
        return linked

    def restore_descent(self, previous, current, ts):
        pose = current.pose
        if (0 < ts - previous.ts <= min(SHORT_POSE_GAP, self.config.max_gap)
                and pose.angle >= self.config.lying_angle
                and len(pose.joints.keys() & previous.pose.joints.keys()) >= 4
                and self._cost(previous.pose, pose) <= 0.85):
            # Only carry measured descent. The new track confirms its own low posture
            # and never inherits the previous identity or time spent motionless.
            history = previous.descent_history_before_gap()
            if history:
                current.history.extend(history)
                current.samples.extend(previous.samples)

    @staticmethod
    def _cost(a, b):
        scale = max(a.scale, b.scale)
        return (0.65 * dist(a.hip, b.hip) + 0.35 * dist(a.shoulder, b.shoulder)) / scale

