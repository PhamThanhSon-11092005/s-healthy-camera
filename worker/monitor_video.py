"""OpenCV input, Pose Landmarker and an offline annotated preview."""
import csv
import re
from collections import deque
from math import ceil
from pathlib import Path
from threading import Condition, Thread
import time
from zipfile import ZipFile

import cv2
import mediapipe as mp
import numpy as np

from monitor_rules import BONES, Tracker, make_pose, upper_body_points


def capture(source, open_timeout=14000, read_timeout=5000):
    params = [cv2.CAP_PROP_OPEN_TIMEOUT_MSEC, open_timeout, cv2.CAP_PROP_READ_TIMEOUT_MSEC, read_timeout]
    stream = cv2.VideoCapture(str(source), cv2.CAP_FFMPEG, params)
    if not stream.isOpened():
        stream.release()
        raise OSError("OpenCV could not open the video source")
    return stream


class LatestRtspFrames:
    """Continuously drain RTSP, with one replaceable decoded frame for the analyzer."""

    def __init__(self, source):
        try:
            self.stream = capture(source, open_timeout=6000, read_timeout=2500)
        except cv2.error:
            raise OSError("OpenCV could not open the internal RTSP stream") from None
        self.condition = Condition()
        self.latest = None
        self.stopping = self.ended = False
        self.frames_read = 0
        self.reader = Thread(target=self.receive, name="shealthy-rtsp-reader", daemon=True)
        self.reader.start()

    def receive(self):
        try:
            while True:
                with self.condition:
                    if self.stopping:
                        return
                ok, frame = self.stream.read()
                if not ok:
                    return
                pts = self.stream.get(cv2.CAP_PROP_POS_MSEC)
                sample = frame, pts, time.monotonic(), time.time()
                with self.condition:
                    self.latest = sample
                    self.condition.notify()
        except cv2.error:
            pass  # FFmpeg diagnostics can include the private RTSP URL.
        finally:
            self.stream.release()
            with self.condition:
                self.ended = True
                self.condition.notify()

    def read(self):
        deadline = time.monotonic() + 3
        with self.condition:
            while not self.stopping:
                if self.latest is not None:
                    frame, self.pts, self.received_at, self.received_wall = self.latest
                    self.latest = None
                    if time.monotonic() - self.received_at <= 0.5:
                        self.frames_read += 1
                        return True, frame
                remaining = deadline - time.monotonic()
                if self.ended or remaining <= 0:
                    break
                self.condition.wait(remaining)
        return False, None

    def __enter__(self):
        return self

    def __exit__(self, *_):
        with self.condition:
            self.stopping = True
            self.condition.notify()
        self.reader.join(timeout=3)


def image_number(name):
    match = re.search(r"(\d+)$", Path(name).stem)
    return int(match.group(1)) if match else None


def read_image_frames(source, sync, fps):
    timestamps = {}
    if sync:
        with sync.open(newline="", encoding="utf-8-sig") as file:
            for row in csv.reader(file):
                if len(row) < 2:
                    raise ValueError("Synchronization CSV must contain frame number and milliseconds")
                number, seconds = int(row[0]), float(row[1]) / 1000
                if number in timestamps:
                    raise ValueError(f"Duplicate timestamp for frame {number}")
                timestamps[number] = seconds

    def images(names, load):
        matched = sorted((number, str(name)) for name in names
                         if Path(name).suffix.lower() in {".png", ".jpeg", ".jpg"}
                         and (number := image_number(name)) is not None)
        if not matched:
            raise ValueError("No numbered images found")
        first = matched[0][0]
        previous = float("-inf")
        for number, name in matched:
            ts = timestamps[number] if sync else (number - first) / fps
            if not ts > previous:
                raise ValueError("Image sequence timestamps must increase without duplicates")
            previous = ts
            frame = cv2.imdecode(np.frombuffer(load(name), dtype=np.uint8), cv2.IMREAD_COLOR)
            if frame is None:
                raise ValueError(f"Cannot decode {name}")
            yield ts, frame

    if source.is_dir():
        yield from images(source.rglob("*"), lambda name: Path(name).read_bytes())
    else:
        with ZipFile(source) as archive:
            yield from images(archive.namelist(), archive.read)


def read_video_frames(source, fps_override):
    stream = capture(source)
    fps = fps_override or stream.get(cv2.CAP_PROP_FPS)
    previous = -1.0
    index = 0
    try:
        while True:
            ok, frame = stream.read()
            if not ok:
                break
            ts = index / fps if fps_override else stream.get(cv2.CAP_PROP_POS_MSEC) / 1000
            if not ts > previous:
                raise ValueError("Missing or repeated decoder timestamp. Specify --fps only for known constant-rate video.")
            yield ts, frame
            previous = ts
            index += 1
    finally:
        stream.release()


class Analyzer:
    def __init__(self, model, config, max_people=4, identify=None):
        self.options = mp.tasks.vision.PoseLandmarkerOptions(
            base_options=mp.tasks.BaseOptions(model_asset_path=str(model)),
            running_mode=mp.tasks.vision.RunningMode.VIDEO, num_poses=max_people,
            min_pose_detection_confidence=0.5, min_pose_presence_confidence=0.5)
        self.model = None
        self.upper_body_model = None
        self.tracker = Tracker(config)
        self.config = config
        self.identify = identify
        self.reset()

    def __enter__(self):
        return self

    def __exit__(self, *_):
        if self.model is not None:
            self.model.close()
        if self.upper_body_model is not None:
            self.upper_body_model.close()

    def reset(self):
        self.tracker.reset()
        self.last_ts = None
        self.last_image = None
        self.same_since = None
        self.visible_poses = []
        self.face_last = float("-inf")
        if self.model is not None:
            self.model.close()
            self.model = None
        self.last_model_time = -1

    def step(self, ts, frame):
        if self.last_ts is not None and not 0 < ts - self.last_ts <= self.config.max_gap:
            self.reset()
        self.last_ts = ts
        self.visible_poses = []
        small = cv2.resize(frame, (96, 72), interpolation=cv2.INTER_AREA)
        unchanged = self.last_image is not None and cv2.absdiff(small, self.last_image).mean() < 0.12
        if unchanged:
            if self.same_since is None:
                self.same_since = ts
            for track in self.tracker.tracks:
                track.still_since = None
            if ts - self.same_since >= self.config.freeze_after:
                self.tracker.reset()
                return [], [], "FROZEN"
            return [], [], "REPEATED_FRAME"
        else:
            self.same_since = None
            self.last_image = small

        height, width = frame.shape[:2]
        ratio = width / height
        rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
        image = mp.Image(image_format=mp.ImageFormat.SRGB, data=rgb)
        if self.model is None:
            self.model = mp.tasks.vision.PoseLandmarker.create_from_options(self.options)
        model_time = max(self.last_model_time + 1, round(ts * 1000))
        self.last_model_time = model_time
        result = self.model.detect_for_video(image, model_time)
        poses = []
        for landmarks in result.pose_landmarks:
            pose = make_pose(landmarks, ratio)
            if pose is not None:
                poses.append(pose)
            elif (points := upper_body_points(landmarks, ratio)):
                self.visible_poses.append((None, points))
        tracks = self.tracker.associate(poses, ts)
        if tracks and self.identify:
            self.identify(frame, poses, tracks)
        events, rows, valid_tracks = [], [], []
        for pose, track in zip(poses, tracks):
            sample, event = track.observe(pose, ts, ratio)
            if sample is not None:
                rows.append((track, sample))
                valid_tracks.append(track)
                self.visible_poses.append((track.profile_id, pose.display_joints or pose.joints))
            if event is not None:
                events.append(event)
        self.tracker.tracks = valid_tracks
        if not self.visible_poses:
            self.visible_poses = self.detect_cropped_upper_body(rgb, ratio)
        return rows, events, "OBSERVED" if valid_tracks else "NO_RELIABLE_POSE"

    def detect_cropped_upper_body(self, rgb, ratio):
        # Leave room below the image so the model can locate a torso cut off by
        # the frame. Only draw landmarks inside the original image.
        if self.upper_body_model is None:
            options = mp.tasks.vision.PoseLandmarkerOptions(
                base_options=self.options.base_options, num_poses=self.options.num_poses,
                min_pose_detection_confidence=self.options.min_pose_detection_confidence,
                min_pose_presence_confidence=self.options.min_pose_presence_confidence)
            self.upper_body_model = mp.tasks.vision.PoseLandmarker.create_from_options(options)
        height = rgb.shape[0]
        padded = cv2.copyMakeBorder(rgb, 0, height // 2, 0, 0, cv2.BORDER_CONSTANT)
        image = mp.Image(image_format=mp.ImageFormat.SRGB, data=padded)
        return [(None, points) for landmarks in self.upper_body_model.detect(image).pose_landmarks
                if (points := upper_body_points(landmarks, ratio, len(padded) / height))]


class Preview:
    def __init__(self, path, fps, manual):
        self.path, self.fps, self.manual = path, fps, manual
        self.writer = None
        self.rows = deque()
        self.last = None
        self.start = None
        self.count = 0

    def write(self, frame, ts, tracks, events, state):
        original_height, original_width = frame.shape[:2]
        width = max(640, original_width)
        height = round(original_height * width / original_width)
        annotated = cv2.resize(frame, (width, height))
        colors = ((80, 240, 135), (255, 180, 60), (255, 110, 210), (60, 180, 250))
        for i, (track, _) in enumerate(tracks):
            color = colors[i % len(colors)]
            points = {k: (round(x * height), round(y * height)) for k, (x, y) in track.pose.joints.items()}
            for left, right in BONES:
                if left in points and right in points:
                    cv2.line(annotated, points[left], points[right], color, 2, cv2.LINE_AA)
            for xy in points.values():
                cv2.circle(annotated, xy, 4, color, -1, cv2.LINE_AA)
            if 23 in points:
                self.label(annotated, track.id[:6], points[23], color)
        self.label(annotated, f"{ts:.2f}s  {state}", (12, 25), (255, 255, 255))
        if events and 0 <= ts - events[-1].ts < 2:
            self.label(annotated, f"DETECTED: {events[-1].kind}", (12, 52), (50, 80, 255))

        # Show the tracked subject of the latest alert while they remain visible.
        target = next(((track, sample) for track, sample in tracks if events and track.id == events[-1].track_id),
                      tracks[0] if tracks else None)
        self.rows.append((ts, target[0].id, target[1]) if target else (ts, None, None))
        while self.rows and self.rows[0][0] < ts - 8.1:
            self.rows.popleft()
        chart = np.full((255, width, 3), (24, 22, 20), dtype=np.uint8)
        tags = "Red: system detection    Amber: reference label    Time: seconds"
        self.label(chart, tags, (10, 248), (230, 230, 230))
        start = max(self.start or 0, ts - 8)
        right = max(start + 1, ts)
        def chart_x(time):
            return 190 + round((time - start) / (right - start) * (width - 210))

        for i, (name, bound, prop) in enumerate((("Hip y (%)   down +", 100, "hip_percent"),
                                                   ("Torso (deg)  0 = vertical", 90, "angle"),
                                                   ("Motion (torso/s)", 4, "motion"))):
            if prop == "motion":
                bound = max(bound, ceil(max((sample.motion for _, _, sample in self.rows if sample is not None),
                                            default=0)))
            top = 8 + i * 75
            bottom = top + 51
            self.label(chart, name, (8, top + 17), (205, 220, 230))
            self.label(chart, f"0..{bound}", (8, top + 37), (185, 185, 185))
            cv2.rectangle(chart, (190, top), (width - 20, bottom), (90, 90, 90), 1)
            def graph_point(time, sample):
                value = min(bound, getattr(sample, prop))
                py = top + round(value / bound * (bottom - top)) if i == 0 else bottom - round(value / bound * (bottom - top))
                return chart_x(time), py
            previous = None
            for time, track_id, sample in self.rows:
                if time < start or sample is None:
                    previous = None
                    continue
                if previous and previous[0] == track_id:
                    cv2.line(chart, previous[1], graph_point(time, sample), colors[i], 2, cv2.LINE_AA)
                previous = (track_id, graph_point(time, sample))
            markers = [(event.ts, (40, 70, 255)) for event in events] + [(t, (0, 180, 255)) for t in self.manual]
            for marker, color in markers:
                if start <= marker <= ts:
                    x = chart_x(marker)
                    cv2.line(chart, (x, top), (x, bottom), color, 1)
        self.label(chart, f"{start:.1f}s", (190, 230), (210, 210, 210))
        self.label(chart, f"{right:.1f}s", (width - 70, 230), (210, 210, 210))

        combined = np.vstack((annotated, chart))
        # Many codecs require even dimensions. Output duplicates frames only in the preview, never in detection.
        combined = cv2.copyMakeBorder(combined, 0, combined.shape[0] % 2, 0, width % 2,
                                      cv2.BORDER_CONSTANT, value=(0, 0, 0))
        if self.writer is None:
            self.start = ts
            self.writer = cv2.VideoWriter(str(self.path), cv2.VideoWriter_fourcc(*"mp4v"), self.fps,
                                          (combined.shape[1], combined.shape[0]))
            if not self.writer.isOpened():
                raise OSError("Cannot open preview video for writing")
        target = round((ts - self.start) * self.fps)
        while self.count < target:
            self.writer.write(self.last)
            self.count += 1
        self.last = combined

    def close(self):
        if self.writer is not None:
            self.writer.write(self.last)
            self.writer.release()

    @staticmethod
    def label(image, text, origin, color):
        cv2.putText(image, text, origin, cv2.FONT_HERSHEY_SIMPLEX, 0.45, color, 1, cv2.LINE_AA)


def reference_marker(path, sync, clip):
    with sync.open(newline="", encoding="utf-8-sig") as file:
        mapping = {int(row[0]): float(row[1]) / 1000 for row in csv.reader(file)}
    with path.open(newline="", encoding="utf-8-sig") as file:
        for row in csv.reader(file):
            if row[0] == clip and row[2] == "0":
                return mapping[int(row[1])]
    raise ValueError(f"No transitional reference label for {clip}")

