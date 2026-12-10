"""Fetch only declared public fixtures, verifying each file against the release tree."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import time
from urllib.parse import quote
from urllib.request import urlopen


RELEASE = "https://raw.githubusercontent.com/ekramalam/GMDCSA24-A-Dataset-for-Human-Fall-Detection-in-Videos/"


def fetch(row, destination):
    path = destination / Path(row["file"]).name
    revision = row["revision"]
    if len(revision) != 40 or any(c not in "0123456789abcdef" for c in revision):
        raise ValueError("Expected a literal Git revision")
    url = RELEASE + revision + "/" + quote(row["source"])
    for attempt in range(3):
        try:
            if path.exists():
                content = path.read_bytes()
            else:
                with urlopen(url, timeout=90) as response:
                    content = response.read(row["bytes"] + 1)
            digest = hashlib.sha1(f"blob {len(content)}\0".encode() + content).hexdigest()
            if len(content) != row["bytes"] or digest != row["gitBlob"]:
                raise ValueError(f"Release blob did not match for {row['id']}")
            if not path.is_file():
                stage = path.with_suffix(".partial")
                stage.write_bytes(content)
                stage.replace(path)
            return row["id"], len(content), hashlib.sha256(content).hexdigest()
        except OSError:
            if attempt == 2:
                raise
            time.sleep(1 + attempt)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--directory", type=Path, required=True)
    args = parser.parse_args()
    rows = [row for row in json.loads(args.manifest.read_bytes()) if row["partition"] == "independent"]
    args.directory.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=6) as workers:
        for result in workers.map(lambda row: fetch(row, args.directory), rows):
            print(*result, flush=True)


if __name__ == "__main__":
    main()
