"""Prepare disjoint scored intervals from the released CC BY posture recordings."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import subprocess


def labels(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return [(int(r["start_time"]), int(r["end_time"]) + 1, r["action"], r["is_fall"] == "True")
                for r in csv.DictReader(stream)]


def ranges(rows):
    falls = []
    for start, end, action, fall in rows:
        if not fall:
            continue
        if falls and start <= falls[-1][1]:
            falls[-1][1] = max(end, falls[-1][1])
        else:
            falls.append([start, end, action])
    negatives = []
    for start, end, action, fall in rows:
        if fall or action in {"None", "Lie-Stand", "Lie-Sit"}:
            continue
        if any(start < b + 2 and end > a - 3 for a, b, _ in falls):
            continue
        if end - start < 2 and action not in {"Stand-Sit", "Sit-Lie", "Stand-Lie", "Bend", "Squat"}:
            continue
        negatives.append((start, min(start + 6, end), action))
    chosen, action_count = [], {}
    for start, end, action in sorted(negatives, key=lambda r: (r[2], -(r[1] - r[0]), r[0])):
        if action_count.get(action, 0) >= 2 or any(start < b and end > a for a, b, _ in chosen):
            continue
        chosen.append((start, end, action))
        action_count[action] = action_count.get(action, 0) + 1
    return [(a, b, c, True) for a, b, c in falls] + [(a, b, c, False) for a, b, c in chosen]


def make(args):
    args.clip_folder.mkdir(parents=True, exist_ok=True)
    results = []
    for number in args.recordings:
        raw = args.runtime / "external" / f"pat-{number}.mp4"
        annotations = args.runtime / f"pat-valid-labels-{number}.csv"
        with raw.open("rb") as source:
            source_hash = hashlib.file_digest(source, "sha256").hexdigest()
        label_hash = hashlib.sha256(annotations.read_bytes()).hexdigest()
        for start, end, action, fall in ranges(labels(annotations)):
            clip_start = max(0, start - 2.)
            clip_end = end
            kind = "fall" if fall else "adl"
            id_ = f"posture/session-{number}/{kind}-{start:03d}"
            path = args.clip_folder / (id_.replace("/", "_") + ".mp4")
            if not path.is_file():
                result = subprocess.run([str(args.ffmpeg), "-hide_banner", "-loglevel", "error", "-ss", str(clip_start),
                    "-i", str(raw), "-t", str(clip_end - clip_start), "-map", "0:v:0", "-an", "-c:v", "libopenh264",
                    "-b:v", "5M", "-pix_fmt", "yuv420p", "-y", str(path)],
                    capture_output=True, timeout=90)
                if result.returncode:
                    raise RuntimeError(result.stderr.decode("utf-8", "replace"))
            results.append({"id": id_, "group": f"posture/session-{number}", "dataset": "Posture-CCBY",
                "partition": "independent", "camera": f"session-{number}", "lighting": "unlabeled",
                "subject": "one-consenting-actor", "action": action, "fall": fall,
                "onset": start - clip_start if fall else None, "scoreFrom": max(0, start - clip_start - .15) if fall else start - clip_start,
                "scoreTo": clip_end - clip_start, "sourceStart": clip_start,
                "sourceEnd": clip_end, "sourceSha256": source_hash, "labelSha256": label_hash,
                "file": path.relative_to(Path.cwd()).as_posix(), "sync": None, "rgb": False})
        print(f"Prepared session {number}", flush=True)
    args.manifest.write_text(json.dumps(results, indent=2) + "\n", encoding="utf-8")
    print(f"{len(results)} annotated intervals declared before inference.", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    for name in ("runtime", "clip-folder", "manifest", "ffmpeg"):
        cli.add_argument("--" + name, required=True, type=lambda v: Path(v).resolve())
    cli.add_argument("--recordings", nargs="+", type=int, required=True)
    make(cli.parse_args())


if __name__ == "__main__":
    main()
