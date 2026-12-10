import assert from "node:assert/strict";
import test from "node:test";
import { createPoseTracker, poseCandidates } from "../src/features/camera/pose/poseTracking.ts";

const aspect = 4 / 3;

function upperBody(x, visibility = 0.9, upsideDown = false) {
  const direction = upsideDown ? -1 : 1;
  const points = [[0, 0, 0], [2, -0.025, -0.04], [5, 0.025, -0.04],
    [11, -0.14, 0.21], [12, 0.14, 0.21], [13, -0.19, 0.29], [14, 0.19, 0.29]];
  return { points: points.map(([index, dx, dy]) => ({ index, x: x + dx, y: 0.4 + dy * direction, visibility })) };
}

test("rejects guessed shoulders above the nose and accepts a rotated upper body", () => {
  const ghost = upperBody(0.5);
  ghost.points = ghost.points.map(point => point.index >= 11 ? { ...point, y: 0.8 - point.y } : point);
  assert.equal(poseCandidates([ghost, upperBody(0.5)], aspect).length, 1);
  assert.equal(poseCandidates([ghost], aspect).length, 0);
  assert.equal(poseCandidates([upperBody(0.5, 0.9, true)], aspect).length, 1);
});

test("keeps distinct people and removes a weaker duplicate at the same head", () => {
  const candidates = poseCandidates([upperBody(0.30, 0.6), upperBody(0.32), upperBody(0.73)], aspect);
  assert.deepEqual(candidates.map(pose => pose.head.x), [0.32, 0.73]);
});

test("draws an intermediate position and keeps colors when detections change order", () => {
  const tracker = createPoseTracker();
  const update = (poses, now) => tracker.update(poseCandidates(poses, aspect), aspect, now);
  const heads = now => tracker.sample(now).map(pose => [pose.color, pose.points.find(point => point.index === 0).x]);
  update([upperBody(0.30), upperBody(0.70)], 0);
  assert.deepEqual(heads(35), []);
  update([upperBody(0.67), upperBody(0.34)], 65);
  const blended = heads(80);
  assert.ok(blended[0][1] > 0.30 && blended[0][1] < 0.34);
  assert.deepEqual(heads(125), [[0, 0.34], [1, 0.67]]);
});

test("uses less smoothing during fast movement and expires an unseen pose", () => {
  const tracker = createPoseTracker();
  const update = (poses, now) => tracker.update(poseCandidates(poses, aspect), aspect, now);
  const head = now => tracker.sample(now)[0].points.find(point => point.index === 0).x;
  update([upperBody(0.35)], 0);
  update([upperBody(0.36)], 65);
  assert.ok(head(95) < 0.36);
  update([upperBody(0.46)], 145);
  assert.equal(head(175), 0.46);
  update([], 215);
  assert.equal(tracker.sample(364).length, 1);
  assert.equal(tracker.sample(365).length, 0);
});

test("follows a moving arm even when the head stays in place", () => {
  const tracker = createPoseTracker();
  const initial = upperBody(0.5);
  tracker.update(poseCandidates([initial], aspect), aspect, 0);
  const raised = upperBody(0.5);
  raised.points.find(point => point.index === 13).y = 0.45;
  tracker.update(poseCandidates([raised], aspect), aspect, 65);
  assert.equal(tracker.sample(95)[0].points.find(point => point.index === 13).y, 0.45);
});
