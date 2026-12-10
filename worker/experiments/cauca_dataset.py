"""Select the independent CAUCAFall cohort and verify the official video bytes."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import subprocess
import time


HOST = "https://data.mendeley.com"
DATASET = "7w7fccy7ky"
SUBJECTS = (1, 3, 5, 7, 9)


def retrieve(url, max_bytes):
    if not url.startswith(HOST + "/"):
        raise ValueError("Unexpected Mendeley origin")
    for attempt in range(4):
        result = subprocess.run(["curl.exe", "-fsSL", "--max-time", "35", "--max-filesize", str(max_bytes),
                                 "-H", "Accept: application/json, */*", url], capture_output=True)
        if result.returncode == 0:
            if len(result.stdout) > max_bytes:
                raise ValueError("Response exceeds the recorded bound")
            return result.stdout
        if attempt == 3:
            raise OSError(result.stderr.decode("utf-8", "replace").strip() + " " + url)
        time.sleep(1 + attempt)


def listing(job, runtime):
    subject, folder = job
    location = runtime / "cauca-lists" / (folder["id"] + ".json")
    if location.is_file():
        raw = location.read_bytes()
    else:
        raw = retrieve(f"{HOST}/public-api/datasets/{DATASET}/files?folder_id={folder['id']}&version=5",
                       8_000_000)
        location.write_bytes(raw)
    files = json.loads(raw)
    [video] = [f for f in files if f["filename"].lower().endswith(".avi")]
    detail = video["content_details"]
    return {"subject": f"cauca-{subject}", "id": f"cauca/s{subject}/{folder['name'].lower().replace(' ', '-')}",
            "dataset": "CAUCAFall-v5", "partition": "independent", "action": folder["name"],
            "camera": "CAUCAFall-home", "lighting": "unresolved",
            "file": (runtime / "cauca" / video["filename"]).relative_to(Path.cwd()).as_posix(),
            "fall": folder["name"].startswith("Fall "), "onset": None, "sync": None, "rgb": False,
            "officialSha256": detail["sha256_hash"], "size": detail["size"],
            "officialFileId": video["id"], "url": detail["download_url"]}


def download(row):
    dest = Path(row["file"])
    raw = dest.read_bytes() if dest.exists() else retrieve(row["url"], row["size"])
    if len(raw) != row["size"] or hashlib.sha256(raw).hexdigest() != row["officialSha256"]:
        raise ValueError("Hash mismatch: " + row["id"])
    if not dest.is_file():
        dest.write_bytes(raw)
    print(row["id"], row["size"], row["officialSha256"], flush=True)


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--runtime", type=Path, required=True)
    args.add_argument("--manifest", type=Path, required=True)
    args = args.parse_args()
    runtime = args.runtime.resolve()
    (runtime / "cauca-lists").mkdir(exist_ok=True)
    (runtime / "cauca").mkdir(exist_ok=True)
    folders = json.loads((runtime / "cauca-folders.json").read_bytes())
    parents = {f["id"]: n for f in folders for n in SUBJECTS if f["name"] == f"Subject.{n}"}
    jobs = [(parents[f["parent_id"]], f) for f in folders if f.get("parent_id") in parents]
    assert len(jobs) == 50
    with ThreadPoolExecutor(8) as jobs_pool:
        rows = sorted(jobs_pool.map(lambda job: listing(job, runtime), jobs), key=lambda r: r["id"])
        args.manifest.write_text(json.dumps(rows, indent=2) + "\n", encoding="utf-8")
        list(jobs_pool.map(download, rows))


if __name__ == "__main__":
    main()
