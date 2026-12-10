"""Evaluate Pose Landmarker against independent COCO pixel annotations."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from math import dist
from pathlib import Path
from urllib.request import urlopen
from zipfile import ZipFile


JOINTS = {5: 11, 6: 12, 11: 23, 12: 24, 13: 25, 14: 26, 15: 27, 16: 28}


def write(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def prepare(args):
    with ZipFile(args.annotations) as archive, archive.open("annotations/person_keypoints_val2017.json") as stream:
        ground = json.load(stream)
    images = {i["id"]: i for i in ground["images"] if i["license"] in (4, 5)}
    licenses = {l["id"]: l for l in ground["licenses"]}
    counts = Counter(label["image_id"] for label in ground["annotations"] if label["num_keypoints"] > 0)
    strata = {}
    for label in ground["annotations"]:
        image = images.get(label["image_id"])
        if image is None or counts[label["image_id"]] != 1 or label["iscrowd"] or label["num_keypoints"] < 9:
            continue
        points = [label["keypoints"][3 * idx:3 * idx + 3] for idx in JOINTS]
        if not all(row[2] for row in points[:4]) or sum(row[2] > 0 for row in points) < 6:
            continue
        shoulders = tuple((points[0][i] + points[1][i]) / 2 for i in (0, 1))
        hips = tuple((points[2][i] + points[3][i]) / 2 for i in (0, 1))
        torso = dist(shoulders, hips)
        if torso < 10:
            continue
        scale = "small" if torso / image["height"] < .12 else "medium" if torso / image["height"] < .24 else "large"
        visibility = "partially-occluded" if any(p[2] == 1 for p in points) else "labeled-visible"
        row = {"id": image["id"], "file": image["file_name"], "license": licenses[image["license"]],
               "original": image["flickr_url"], "width": image["width"], "height": image["height"],
               "scale": scale, "visibility": visibility, "torsoPixels": torso, "points": points,
               "bbox": label["bbox"]}
        strata.setdefault((scale, visibility), []).append(row)
    selected = []
    for key in sorted(strata):
        choices = sorted(strata[key], key=lambda r: hashlib.sha256(f"rc-landmarks/{r['id']}".encode()).digest())
        selected.extend(choices[:5])
    write(args.manifest, selected)
    print(f"Declared {len(selected)} COCO images before inference.")


def fetch(args):
    args.images.mkdir(parents=True, exist_ok=True)

    def image(row):
        file = row["file"]
        if file != f"{row['id']:012d}.jpg":
            raise ValueError("Unexpected COCO filename")
        path = args.images / file
        if not path.is_file():
            with urlopen("https://s3.amazonaws.com/images.cocodataset.org/val2017/" + file, timeout=35) as response:
                data = response.read(16 * 1024 * 1024 + 1)
            if not data.startswith(b"\xff\xd8\xff") or len(data) > 16 * 1024 * 1024:
                raise ValueError(f"Invalid JPEG for {row['id']}")
            path.write_bytes(data)
        return file, hashlib.sha256(path.read_bytes()).hexdigest()

    with ThreadPoolExecutor(5) as jobs:
        for file, digest in jobs.map(image, json.loads(args.manifest.read_bytes())):
            print(file, digest, flush=True)


def measure(args):
    import cv2
    import mediapipe as mp
    import numpy as np

    records = []
    options = mp.tasks.vision.PoseLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=str(args.model)),
        running_mode=mp.tasks.vision.RunningMode.IMAGE, num_poses=1,
        min_pose_detection_confidence=.5, min_pose_presence_confidence=.5)
    with mp.tasks.vision.PoseLandmarker.create_from_options(options) as landmarker:
        for row in json.loads(args.manifest.read_bytes()):
            path = args.images / row["file"]
            if not path.is_file():
                records.append({"id": row["id"], "error": "Image unavailable"})
                continue
            bgr = cv2.imdecode(np.frombuffer(path.read_bytes(), np.uint8), cv2.IMREAD_COLOR)
            if bgr is None or bgr.shape[:2] != (row["height"], row["width"]):
                records.append({"id": row["id"], "error": "Image dimensions do not match the annotation"})
                continue
            image = mp.Image(image_format=mp.ImageFormat.SRGB, data=cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB))
            result = landmarker.detect(image)
            pose = result.pose_landmarks[0] if result.pose_landmarks else None
            points = []
            for annotated, mapping in zip(row["points"], JOINTS.items()):
                ground_x, ground_y, visibility = annotated
                if visibility == 0:
                    continue
                point = pose[mapping[1]] if pose else None
                q = min(point.visibility, point.presence) if point else None
                error = dist((point.x * row["width"], point.y * row["height"]), (ground_x, ground_y)) if q is not None else None
                points.append({"joint": mapping[0], "v": visibility, "confidence": q,
                               "errorPx": error, "errorPerTorso": error / row["torsoPixels"] if error is not None else None})
            records.append({"id": row["id"], "scale": row["scale"], "visibility": row["visibility"],
                            "detected": pose is not None, "points": points})

    def stats(rows):
        points = [j for item in rows for j in item.get("points", [])]
        valid = [j for j in points if j["confidence"] is not None and j["confidence"] >= .48]
        errors = [r["errorPx"] for r in valid]
        return {"labeled": len(points), "returnedAboveConfidence": len(valid),
                "pck20OfLabeled": sum(j["errorPerTorso"] <= .2 for j in valid) / len(points) if points else None,
                "validPxP50P95": np.percentile(errors, [50, 95]).tolist() if errors else None}

    scopes = {"overall": records}
    scopes.update({s: [r for r in records if r.get("scale") == s] for s in ("small", "medium", "large")})
    scopes.update({k: [{"points": [p for p in r.get("points", []) if p["v"] == v]} for r in records]
                   for k, v in [("visible-joints", 2), ("occluded-joints", 1)]})
    write(args.output, {"images": records, "groups": {key: stats(rows) for key, rows in scopes.items()}})
    print(json.dumps({key: stats(rows) for key, rows in scopes.items()}))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("mode", choices=("prepare", "fetch", "measure"))
    cli.add_argument("--manifest", type=Path, required=True)
    cli.add_argument("--annotations", type=Path)
    cli.add_argument("--images", type=Path)
    cli.add_argument("--model", type=Path)
    cli.add_argument("--output", type=Path)
    args = cli.parse_args()
    {"prepare": prepare, "fetch": fetch, "measure": measure}[args.mode](args)


if __name__ == "__main__":
    main()
