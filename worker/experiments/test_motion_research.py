"""Safety and invariance checks for the offline motion candidates."""
import math
from pathlib import Path
import sys
import unittest

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from benchmark_association import body, synthetic, Motion, score
from motion_research import windows


def clip(theta=0, scale=1, remove_ankles=False):
    cosine, sine = math.cos(theta), math.sin(theta)
    frames = []
    for i in range(32):
        phase = min(1, max(0, (i - 10) / 12))
        points = body(.25 + phase * .23, .40 + phase * .07, .45, phase * .86)
        for key, (x, y, q) in points.items():
            points[key] = [scale * (x * cosine - y * sine) + .1, scale * (x * sine + y * cosine) + .2,
                           0 if remove_ankles and key in {"27", "28"} else q]
        frames.append({"t": i / 30, "pose": [points], "state": "OBSERVED"})
    return {"frames": frames}


class MotionChecks(unittest.TestCase):
    def test_rotation_and_uniform_scale_invariance(self):
        one = windows(clip())
        two = windows(clip(.58, .67))
        self.assertGreater(len(one), 10)
        self.assertEqual(len(one), len(two))
        for (_, _, a, gate_a), (_, _, b, gate_b) in zip(one, two, strict=True):
            np.testing.assert_allclose(a, b, atol=3e-6)
            self.assertEqual(gate_a, gate_b)

    def test_ankles_are_optional(self):
        original = windows(clip())
        masked = windows(clip(remove_ankles=True))
        self.assertEqual(len(original), len(masked))
        self.assertEqual([item[-1] for item in original], [item[-1] for item in masked])

    def test_no_detection_without_observed_motion(self):
        frames = clip()["frames"]
        fixed = frames[0]["pose"]
        for i, frame in enumerate(frames):
            frame["pose"] = [] if 16 <= i <= 20 else fixed
        output = windows({"frames": frames})
        self.assertTrue(output)
        self.assertFalse(any(row[-1] for row in output))

    def test_timestamp_break_drops_history(self):
        frames = clip()["frames"]
        for frame in frames[21:]:
            frame["t"] += 1.0
        self.assertTrue(all(t < 1.0 for t, *_ in windows({"frames": frames})))

    def test_crowded_crossing_does_not_merge_identities(self):
        result = score(Motion(), synthetic("motion-cross"))
        self.assertEqual(result["mixedIdentityTracks"], 0)
        self.assertGreater(result["idSwitches"], 0)

    def test_occlusion_then_new_people_does_not_reuse_identities(self):
        result = score(Motion(), synthetic("ambiguous-reappear"))
        self.assertEqual(result["mixedIdentityTracks"], 0)


if __name__ == "__main__":
    unittest.main()
