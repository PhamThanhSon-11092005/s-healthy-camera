"""Declare URFD development/validation and an external subject-separated test."""
import argparse
import csv
import hashlib
import json
import re
from pathlib import Path


def ordered(rows):
    return sorted(rows, key=lambda row: hashlib.sha256(("shealthy-rc-v1/" + row["id"]).encode()).digest())


def urfd(root):
    lab = root / "target/fall-lab"
    middle = root / "target/final-system-audit/runtime/data"
    audit = root / "target/acceptance-audit"
    archive = audit / "runtime/data"
    fallback = {row["clip"] for row in json.loads((audit / "evidence/holdout-extra-after.json").read_bytes())["rgb"]}
    markers = {}
    with (lab / "urfall-cam0-falls.csv").open(encoding="utf-8-sig") as stream:
        for clip, idx, label, *_ in csv.reader(stream):
            markers.setdefault(clip, {}).setdefault(int(label), int(idx))
    for kind, last in [("fall", 30), ("adl", 40)]:
        rows = []
        for i in range(1, last + 1):
            clip = f"{kind}-{i:02}"
            folder = lab if i <= 9 else middle if i <= 13 else archive
            sync = folder / (clip + "-data.csv")
            use_rgb = i <= 13 or clip in fallback
            media = folder / f"{clip}-cam0{'-rgb.zip' if use_rgb else '.mp4'}"
            with sync.open(encoding="utf-8-sig") as stream:
                times = {int(r[0]): float(r[1]) / 1000 for r in csv.reader(stream)}
            onset = times[markers[clip][0]] if kind == "fall" else None
            low = times[markers[clip][1]] if kind == "fall" and 1 in markers[clip] else onset
            row = {"id": "urfd/" + clip + "/cam0", "group": "urfd/" + clip,
                   "dataset": "URFD", "camera": "cam0", "fall": kind == "fall", "onset": onset,
                   "low": low, "file": media.relative_to(root).as_posix(),
                   "sync": sync.relative_to(root).as_posix(), "rgb": use_rgb}
            rows.append(row)
        validation = {row["group"] for row in ordered(rows)[:int(len(rows) * .3)]}
        for row in rows:
            row["partition"] = "validation" if row["group"] in validation else "train"
            yield row
            clip = row["group"].split("/")[-1]
            alternate = archive / f"{clip}-cam1.mp4"
            if alternate.is_file():
                # The original capture is paired and must stay in the same partition.
                # Camera 1 has no synchronized event time here, so it is diagnostic only.
                yield {**row, "id": "urfd/" + clip + "/cam1", "camera": "cam1",
                       "onset": None, "low": None, "file": alternate.relative_to(root).as_posix(),
                       "sync": None, "rgb": False, "partition": "diagnostic"}


def external(root, runtime):
    tree = json.loads((runtime / "gmdcsa-tree.json").read_bytes())
    files = {row["path"]: row for row in tree["tree"] if row["type"] == "blob"}
    regex = re.compile(r"([^;:,\[\]]+)\[\s*(\d+(?:\.\d+)?)(?:\s+to\s+|\s+)(\d+(?:\.\d+)?)\s*\]", re.I)
    for subject in range(1, 5):
        for label in ("ADL", "Fall"):
            candidates = []
            with (runtime / "gmdcsa" / f"s{subject}-{label}.csv").open(encoding="utf-8-sig") as stream:
                for fields in list(csv.reader(stream))[1:]:
                    if not fields or not re.fullmatch(r"\d+\.mp4", fields[0].strip(), re.I):
                        continue
                    name, lighting = fields[0].strip(), fields[2].strip()
                    remote = f"Subject {subject}/{label}/{name}"
                    if remote not in files:
                        raise ValueError(f"No blob in release for {remote}")
                    actions = [{"action": match[0].strip(), "from": float(match[1]), "to": float(match[2])}
                               for match in regex.findall(fields[-1])]
                    falls = [item for item in actions if item["action"].lower().startswith("fall")]
                    if label == "Fall" and not falls:
                        print(f"Excluded before inference, missing valid fall timing: {remote}")
                        continue
                    id_ = f"gmdcsa/s{subject}/{label.lower()}/{Path(name).stem}"
                    local = runtime / "gmdcsa" / f"s{subject}-{label.lower()}-{name}"
                    candidates.append({"id": id_, "group": id_, "dataset": "GMDCSA24", "partition": "independent",
                                       "subject": subject, "camera": "room", "lighting": lighting, "actions": actions,
                                       "fall": label == "Fall", "onset": min((r["from"] for r in falls), default=None),
                                       "low": None, "file": local.relative_to(root).as_posix(),
                                       "gitBlob": files[remote]["sha"], "bytes": files[remote]["size"],
                                       "source": remote, "revision": tree["sha"], "rgb": False, "sync": None})
            # Select a fixed number before running inference. Prioritize uncovered
            # activity/light strata using labels supplied by the publisher.
            remaining = ordered(candidates)
            coverage = set()
            for _ in range(min(8, len(remaining))):
                def strata(row):
                    return {row["lighting"].lower(), *(r["action"].strip().lower() for r in row["actions"])}
                best = max(remaining, key=lambda row: len(strata(row) - coverage))
                coverage.update(strata(best))
                remaining.remove(best)
                yield best


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--runtime", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    root = Path.cwd()
    rows = list(urfd(root)) + list(external(root, args.runtime.resolve()))
    args.output.write_text(json.dumps(rows, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Declared {len(rows)} rows without running inference.")


if __name__ == "__main__":
    main()
