"""Train CPU-only candidates on predeclared groups, then evaluate frozen models."""
import argparse
from collections import Counter
import hashlib
import json
from math import sqrt
from pathlib import Path
from statistics import median
import time

import cv2
import numpy as np


THRESHOLDS = (.55, .65, .75, .85, .90)
MIN_HOLD = .12
MIN_LEAD_SECONDS = .15


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(args, partitions):
    rows = []
    for row in json.loads(args.manifest.read_bytes()):
        if row["partition"] not in partitions:
            continue
        path = args.traces / (row["id"].replace("/", "_") + ".json")
        if not path.is_file():
            rows.append((row, {"error": "Trace was not produced"}))
        else:
            rows.append((row, json.loads(path.read_bytes())))
    return rows


def training_data(rows):
    examples, labels = [], []
    groups = set()
    for row, trace in rows:
        if "error" in trace:
            continue
        clip = {0: [], 1: []}
        for item in trace["windows"]:
            ts = item["t"]
            if not row["fall"] or ts < row["onset"] - .1:
                clip[0].append(item["values"])
            elif row["low"] <= ts <= row["low"] + 1.30 and item["eligible"]:
                clip[1].append(item["values"])
        for label, windows in clip.items():
            if not windows:
                continue
            for index in np.linspace(0, len(windows) - 1, min(20, len(windows)), dtype=int):
                examples.append(windows[index])
                labels.append(label)
            groups.add(row["group"])
    if len(groups) < 20 or min(Counter(labels).values(), default=0) < 30 or len(set(labels)) != 2:
        raise ValueError("Insufficient timestamped and physically supported training windows")
    return np.asarray(examples, np.float32), np.asarray(labels, np.int32), len(groups)


def forest(examples, labels):
    cv2.setRNGSeed(2659)
    model = cv2.ml.RTrees_create()
    model.setMaxDepth(9)
    model.setMinSampleCount(5)
    model.setActiveVarCount(0)
    model.setPriors(np.asarray([.5 / (labels == c).mean() for c in (0, 1)], dtype=np.float32))
    model.setTermCriteria((cv2.TERM_CRITERIA_MAX_ITER, 120, 0))
    if not model.train(examples, cv2.ml.ROW_SAMPLE, labels):
        raise RuntimeError("OpenCV random forest did not train")
    return model


def probabilities(model, features):
    votes = model.getVotes(features, 0)
    positive = int(np.flatnonzero(votes[0] == 1)[0])
    return (votes[1:, positive] / votes[1:].sum(axis=1)).tolist()


def candidate_events(windows, probabilities_, threshold):
    first = None
    previous = None
    track = None
    events = []
    emitted = set()
    for row, p in zip(windows, probabilities_, strict=True):
        ts = row["t"]
        if row["track"] != track or (previous is not None and ts - previous > .16):
            first = None
        track, previous = row["track"], ts
        if not row["eligible"] or p < threshold:
            first = None
        elif first is None:
            first = ts
        elif ts - first >= MIN_HOLD and track not in emitted:
            events.append(ts)
            emitted.add(track)
    return events


def outcome(row, times):
    if not row["fall"]:
        return dict(predicted=bool(times), detections=times, latency=None, early=[])
    if row["onset"] is None:
        return dict(predicted=bool(times), detections=times, latency=None, early=[])
    early = [t for t in times if t < row["onset"] - MIN_LEAD_SECONDS]
    legal = [t for t in times if t >= row["onset"] - MIN_LEAD_SECONDS]
    return dict(predicted=bool(legal), detections=times,
                latency=round(legal[0] - row["onset"], 3) if legal else None, early=early)


def interval(success, total):
    """Wilson 95% CI, descriptive when recordings within a subject are correlated."""
    if not total:
        return None
    p, zz = success / total, 1.959963984540054 ** 2
    center = (p + zz / (2 * total)) / (1 + zz / total)
    margin = sqrt(zz * (p * (1 - p) / total + zz / (4 * total**2))) / (1 + zz / total)
    return [round(max(0, center - margin), 4), round(min(1, center + margin), 4)]


def metrics(records, name):
    available = [r for r in records if name in r]
    tp = sum(r["fall"] and r[name]["predicted"] for r in available)
    fp = sum(not r["fall"] and r[name]["predicted"] for r in available)
    tn = sum(not r["fall"] and not r[name]["predicted"] for r in available)
    fn = sum(r["fall"] and not r[name]["predicted"] for r in available)
    times = [r[name]["latency"] for r in available if r[name]["latency"] is not None]
    return dict(tp=tp, tn=tn, fp=fp, fn=fn, unavailable=len(records) - len(available),
                precision=tp / (tp + fp) if tp + fp else None, recall=tp / (tp + fn) if tp + fn else None,
                f1=2 * tp / (2 * tp + fp + fn) if tp + fp + fn else None,
                matrix=[[tn, fp], [fn, tp]], recallWilson95=interval(tp, tp + fn),
                falseAlarmWilson95=interval(fp, fp + tn), earlyAlerts=sum(len(r[name]["early"]) for r in available),
                latencySeconds={"n": len(times), "min": min(times), "median": median(times), "max": max(times)}
                if times else None)


def prepare_records(rows, model):
    for row, trace in rows:
        record = {name: row[name] for name in ("id", "fall", "onset", "camera", "partition")}
        record.update(subject=row.get("subject"), lighting=row.get("lighting"), actions=row.get("actions"))
        if "error" in trace:
            yield record, trace, None
            continue
        times = [r["t"] for r in trace["baseline"] if r["kind"] == "FALL"]
        record["rules"] = outcome(row, times)
        record["visiblePoseRatio"] = round(sum("track" in f for f in trace["frames"]) / len(trace["frames"]), 4)
        record["poseStepMs"] = trace["poseStepMs"]
        record["fps"] = len(trace["frames"]) / trace["wallSeconds"]
        p = probabilities(model, np.asarray([i["values"] for i in trace["windows"]], dtype=np.float32)) if trace["windows"] else []
        yield record, trace, p


def score(prepared, thresholds):
    result = []
    for row, trace, p in prepared:
        record = dict(row)
        if p is None:
            result.append({**record, "error": trace["error"]})
            continue
        for family, threshold in thresholds.items():
            proposed = candidate_events(trace["windows"], p, threshold)
            if family == "hybrid":
                # A strict learned path may supplement the existing worker.
                # Record the earliest decision from the two alternatives.
                proposed = sorted(set(proposed + record["rules"]["detections"]))
            record[family] = outcome(row, proposed)
        result.append(record)
    return result


def train(args):
    rows = load(args, {"train"})
    if any("error" in trace for _, trace in rows):
        raise ValueError("Training traces must be complete before fitting")
    train_x, train_y, groups = training_data(rows)
    model = forest(train_x, train_y)
    model.save(str(args.output / "forest.xml"))
    prepared = list(prepare_records(load(args, {"validation"}), model))
    if any(p is None for _, _, p in prepared):
        raise ValueError("Validation traces must be complete before selecting thresholds")
    baseline = metrics([r for r, _, _ in prepared], "rules")
    validation = {}
    threshold_by_family = {}
    selected = None
    improvement = 0
    for family in ("forest", "hybrid"):
        evaluations = {}
        for value in THRESHOLDS if family == "forest" else THRESHOLDS[2:]:
            evaluations[value] = metrics(score(prepared, {family: value}), family)
        validation[family] = evaluations
        compliant = [v for v, m in evaluations.items()
                     if m["fp"] <= baseline["fp"] and m["earlyAlerts"] <= baseline["earlyAlerts"]]
        pool = compliant or list(evaluations)
        threshold = max(pool, key=lambda v: (evaluations[v]["tp"], -evaluations[v]["fp"],
                                             -evaluations[v]["earlyAlerts"], v))
        threshold_by_family[family] = threshold
        gain = evaluations[threshold]["tp"] - baseline["tp"]
        if compliant and gain > improvement:
            selected, improvement = family, gain

    manifest_hash = digest(args.manifest)
    seal = {"manifest": manifest_hash, "model": digest(args.output / "forest.xml"),
            "source": digest(Path(__file__)), "features": digest(Path(__file__).with_name("extract_fall_features.py")),
            "selected": selected, "thresholds": threshold_by_family,
            "trainGroups": groups, "trainWindowCounts": dict(Counter(int(c) for c in train_y)),
            "featureCount": train_x.shape[1], "baselineValidation": baseline, "validation": validation,
            "promotionCriteria": "No FP/early increase; recall +10pp; increase on >=2 subjects, no subject recall decrease; >=90% complete"}
    write_json(args.output / "frozen.json", seal)
    write_json(args.output / "validation.json", score(prepared, threshold_by_family))
    print(json.dumps(seal, ensure_ascii=False), flush=True)


def evaluate(args):
    seal = json.loads((args.output / "frozen.json").read_bytes())
    if (seal["manifest"] != digest(args.manifest) or seal["model"] != digest(args.output / "forest.xml")
            or seal["source"] != digest(Path(__file__))
            or seal["features"] != digest(Path(__file__).with_name("extract_fall_features.py"))):
        raise ValueError("Manifest, model, or evaluation source changed after selection")
    rows = load(args, {"independent", "diagnostic"})
    if any(trace["error"] == "Trace was not produced" for _, trace in rows if "error" in trace):
        raise ValueError("Wait until each predeclared clip has an explicit result")
    model = cv2.ml.RTrees_load(str(args.output / "forest.xml"))
    prepared = list(prepare_records(rows, model))
    records = score(prepared, seal["thresholds"])
    independent = [r for r in records if r["partition"] == "independent"]
    groups = {"overall": independent, "overhead-diagnostic": [r for r in records if r["partition"] == "diagnostic"]}
    groups.update({f"subject-{s}": [r for r in independent if r["subject"] == s] for s in range(1, 5)})
    for lighting in sorted({r["lighting"] for r in independent}):
        groups[f"lighting/{lighting}"] = [r for r in independent if r["lighting"] == lighting]
    groups["pose-gaps>=10pct"] = [r for r in independent if r.get("visiblePoseRatio", 1) <= .90]
    groups["pose-gaps<10pct"] = [r for r in independent if r.get("visiblePoseRatio", 0) > .90]
    summary = {group: {name: metrics(items, name) for name in ("rules", *seal["thresholds"])}
               for group, items in groups.items()}
    chosen = seal["selected"]
    promote = False
    if chosen:
        baseline, comparison = (summary["overall"][name] for name in ("rules", chosen))
        gains = [summary[f"subject-{s}"][chosen]["tp"] - summary[f"subject-{s}"]["rules"]["tp"] for s in range(1, 5)]
        promote = (comparison["fp"] <= baseline["fp"] and comparison["earlyAlerts"] <= baseline["earlyAlerts"]
                   and (comparison["recall"] or 0) - (baseline["recall"] or 0) >= .10
                   and min(gains) >= 0 and sum(n > 0 for n in gains) >= 2
                   and comparison["unavailable"] <= .10 * len(independent))
    trace = next(t for _, t, p in prepared if p and t["windows"])
    sample = np.asarray([trace["windows"][0]["values"]], np.float32)
    calls = []
    for _ in range(1000):
        start = time.perf_counter_ns()
        probabilities(model, sample)
        calls.append((time.perf_counter_ns() - start) / 1e6)
    report = {"selected": chosen, "promotionGatePassed": promote, "groups": summary, "clips": records,
              "forestSingleWindowMs": [float(n) for n in np.percentile(calls, [50, 95, 99])]}
    write_json(args.output / "independent.json", report)
    print(json.dumps({"selected": chosen, "promotionGatePassed": promote, **summary["overall"]}), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("train", "evaluate"))
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--traces", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    (train if args.mode == "train" else evaluate)(args)


if __name__ == "__main__":
    main()
