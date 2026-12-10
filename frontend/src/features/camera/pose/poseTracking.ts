import type { PoseFrame } from "../../../app/api/api";

type Position = { x: number; y: number };
type Point = PoseFrame["poses"][number]["points"][number] & { visibility?: number };
type Candidate = { points: Map<number, Point>; head?: Point; center: Position; size: number; score: number };
type Track = { pose: Candidate; color: number; seenAt: number; confirmed: boolean; aspect: number;
  previous: Map<number, Point> };

const core = [0, 11, 12, 23, 24];
const links = [[0, 11], [0, 12], [11, 12], [11, 13], [12, 14], [11, 23], [12, 24],
  [23, 24], [23, 25], [24, 26], [25, 27], [26, 28]];

function distance(a: Position, b: Position, aspect: number) {
  return Math.hypot((a.x - b.x) * aspect, a.y - b.y);
}

function midpoint(a?: Position, b?: Position) {
  return a && b ? { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 } : undefined;
}

export function poseCandidates(poses: { points: Point[] }[], aspect: number) {
  const candidates: Candidate[] = [];
  for (const pose of poses) {
    const points = new Map(pose.points.filter(({ x, y }) => x >= 0 && x <= 1 && y >= 0 && y <= 1)
      .map(point => [point.index, point]));
    const anchors = core.flatMap(index => points.get(index) ?? []);
    if (anchors.length < 2 || !links.some(([from, to]) => {
      const a = points.get(from), b = points.get(to);
      return a && b && distance(a, b, aspect) >= 0.035;
    })) continue;

    const head = points.get(0);
    const shoulders = midpoint(points.get(11), points.get(12));
    const hips = midpoint(points.get(23), points.get(24));
    const eyes = midpoint(points.get(2), points.get(5));
    if (head && shoulders && eyes && !hips) {
      // A cropped pose can put guessed shoulders on the eye side of the nose.
      // Compare in the person's coordinates so tilted or inverted faces still work.
      const faceLength = distance(eyes, head, aspect);
      const neckLength = distance(head, shoulders, aspect);
      const projection = (head.x - eyes.x) * (shoulders.x - head.x) * aspect ** 2
        + (head.y - eyes.y) * (shoulders.y - head.y);
      if (faceLength > 0.018 && neckLength > 0.06 && projection < -0.65 * faceLength * neckLength) continue;
    }

    const center = head ?? shoulders ?? hips ?? anchors[0];
    const size = Math.max(0.06, ...anchors.map(point => distance(point, center, aspect)));
    const confidence = anchors.reduce((sum, point) => sum + (point.visibility ?? 1), 0) / anchors.length;
    const score = confidence * 4 + anchors.length * 0.4 + (hips ? 1 : 0) + (shoulders ? 0.4 : 0);
    candidates.push({ points, head, center, size, score });
  }

  const unique: Candidate[] = [];
  for (const candidate of candidates.sort((a, b) => b.score - a.score)) {
    const duplicate = unique.some(other => {
      const tolerance = Math.min(0.065, Math.max(0.023, Math.min(other.size, candidate.size) * 0.29));
      if (other.head && candidate.head) return distance(other.head, candidate.head, aspect) < tolerance;
      const shared = core.flatMap(index => {
        const a = other.points.get(index), b = candidate.points.get(index);
        return a && b ? [distance(a, b, aspect)] : [];
      });
      return shared.length >= 2 && shared.every(gap => gap < tolerance);
    });
    if (!duplicate) unique.push(candidate);
  }
  return unique;
}

function positionAt(track: Track, point: Point, now: number) {
  const previous = track.previous.get(point.index);
  const elapsed = now - track.seenAt;
  if (!previous || elapsed >= 72) return point;
  const movement = distance(previous, point, track.aspect) / track.pose.size;
  const blendMs = Math.max(24, 72 - 270 * movement);
  const weight = Math.min(1, Math.max(0, elapsed / blendMs));
  return { ...point, x: previous.x + weight * (point.x - previous.x), y: previous.y + weight * (point.y - previous.y) };
}

function trackDistance(a: Candidate, b: Candidate, aspect: number) {
  if (a.head && b.head) return distance(a.head, b.head, aspect);
  const gaps = core.flatMap(index => {
    const previous = a.points.get(index), current = b.points.get(index);
    return previous && current ? [distance(previous, current, aspect)] : [];
  });
  return gaps.length ? gaps.reduce((sum, gap) => sum + gap, 0) / gaps.length
    : distance(a.center, b.center, aspect);
}

export function createPoseTracker(maxAgeMs = 220) {
  let tracks: Track[] = [];
  return {
    reset() { tracks = []; },
    update(candidates: Candidate[], aspect: number, now: number) {
      tracks = tracks.filter(track => now - track.seenAt < maxAgeMs);
      const matches = tracks.flatMap(track => candidates.flatMap(pose => {
        const gap = trackDistance(track.pose, pose, aspect);
        const limit = Math.min(0.27, Math.max(0.10, Math.max(track.pose.size, pose.size) * 0.65));
        return gap < limit ? [{ track, pose, gap }] : [];
      })).sort((a, b) => a.gap - b.gap);
      const assigned = new Set<Track>();
      const used = new Set<Candidate>();
      for (const { track, pose } of matches) {
        if (assigned.has(track) || used.has(pose)) continue;
        assigned.add(track);
        used.add(pose);
        const previous = Array.from(track.pose.points.values(), point => [point.index, positionAt(track, point, now)] as const);
        track.previous = new Map(previous);
        track.pose = pose;
        track.aspect = aspect;
        track.seenAt = now;
        track.confirmed = true;
      }
      for (const pose of candidates) {
        if (used.has(pose)) continue;
        let color = 0;
        while (tracks.some(track => track.color === color)) color++;
        tracks.push({ pose, color, seenAt: now, confirmed: false, aspect, previous: new Map() });
      }
    },
    sample(now: number) {
      return tracks.filter(track => track.confirmed && now - track.seenAt < maxAgeMs).map(track => ({
        color: track.color,
        points: Array.from(track.pose.points.values(), point => positionAt(track, point, now)),
      }));
    },
  };
}
