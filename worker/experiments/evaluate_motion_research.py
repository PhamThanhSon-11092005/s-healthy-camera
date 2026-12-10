"""Fit offline variants on known sources and compare on previously unseen data."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import sys
import time

import cv2
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from compare_fall_models import forest, interval, probabilities
from motion_research import windows


FAMILIES = {"motionRule": [.42, .56, .75], "forest": [.55, .70, .85], "hybrid": [.65, .80, .90]}
SEED = 2659  # Matches the OpenCV training helper.
MIN_HOLD = .13
METRIC_TARGET = .90


def read(path):
    return json.loads(path.read_bytes())


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write(path, data):
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def cache_windows(args, splits):
    args.cache.mkdir(parents=True, exist_ok=True)
    code_hash = sha(Path(__file__).with_name("motion_research.py"))
    for clip in [r for r in read(args.manifest) if r["partition"] in splits][args.start::args.shards]:
        key = clip["id"].replace("/", "_")
        target = args.cache / (key + ".json")
        if target.is_file():
            existing = read(target)
            if existing.get("featuresSha") == code_hash:
                continue
        source = args.traces / (key + ".json")
        if not source.is_file():
            raise FileNotFoundError(source)
        trace = read(source)
        if "error" in trace:
            data = {"error": trace["error"]}
        else:
            start = time.perf_counter()
            observed = windows(trace)
            data = {"baseline": trace["alerts"], "poseLostRatio": round(
                sum(not f["pose"] for f in trace["frames"]) / len(trace["frames"]), 6),
                "duration": trace["frames"][-1]["t"] - trace["frames"][0]["t"],
                "frames": len(trace["frames"]), "featureWallSeconds": time.perf_counter() - start,
                "poseWallSeconds": trace["wallSeconds"], "poseCPUSeconds": trace["cpuSeconds"],
                "values": [[t, track, yes, x.tolist()] for t, track, x, yes in observed]}
        write(target, {**data, "featuresSha": code_hash})
        print(clip["id"], len(data.get("values", [])), flush=True)


def prepare(args, parts):
    for clip in read(args.manifest):
        if clip["partition"] in parts:
            path = args.cache / (clip["id"].replace("/", "_") + ".json")
            yield clip, read(path)


def fit(rows):
    data, labels = [], []
    sources = Counter()
    for clip, trace in rows:
        if "error" in trace or (clip["fall"] and clip["onset"] is None):
            continue
        groups = defaultdict(list)
        for t, _, physical, values in trace["values"]:
            if not clip["fall"] or t < clip["onset"] - .25:
                groups[0].append(values)
            elif physical and clip["onset"] + .12 <= t <= clip["onset"] + 1.85:
                groups[1].append(values)
        for label, examples in groups.items():
            for i in np.linspace(0, len(examples) - 1, min(22, len(examples)), dtype=int):
                data.append(examples[i])
                labels.append(label)
            sources[f"{clip['dataset']}/{label}"] += int(bool(examples))
    if set(labels) != {0, 1}:
        raise ValueError("No supported labeled windows for one class")
    return forest(np.asarray(data, dtype=np.float32), np.asarray(labels, dtype=np.int32)), Counter(labels), sources


def triggers(data, votes, threshold, family):
    first, last, emitted = {}, {}, set()
    alarms = []
    for (ts, track, physical, values), score in zip(data, votes, strict=True):
        if family == "motionRule":
            # Displacement weighted by relative rotation and contraction.
            translation, rotation, contraction, _, impulse = values[22:27]
            score = translation * (.75 + min(1., rotation + contraction)) * min(1., impulse / 1.9)
        if not physical or score < threshold or ts - last.get(track, ts) > .18:
            first.pop(track, None)
        if physical and score >= threshold:
            start = first.setdefault(track, ts)
            if ts - start >= MIN_HOLD and track not in emitted:
                alarms.append(ts)
                emitted.add(track)
        last[track] = ts
    return alarms


def outcome(row, alarms):
    start, end = row.get("scoreFrom", 0), row.get("scoreTo", float("inf"))
    eligible = [t for t in alarms if start <= t <= end]
    if not row["fall"] or row["onset"] is None:
        return {"hit": bool(eligible), "alarms": eligible, "early": [], "delay": None}
    onset = row["onset"]
    hits = [t for t in eligible if t >= onset - .15]
    return {"hit": bool(hits), "alarms": eligible, "early": [t for t in alarms if t < onset - .15],
            "delay": hits[0] - onset if hits else None}


def rows_with_votes(rows, model):
    for clip, trace in rows:
        data = trace.get("values", [])
        vote = probabilities(model, np.asarray([x[-1] for x in data], np.float32)) if data else []
        yield clip, trace, vote


def score(rows, setting):
    result = []
    for clip, trace, votes in rows:
        item = {**clip, "duration": max(0, min(trace.get("duration", 0), clip.get("scoreTo", float("inf")))
                                       - clip.get("scoreFrom", 0)),
                "poseLostRatio": trace.get("poseLostRatio")}
        if "error" in trace:
            result.append({**item, "error": trace["error"]})
            continue
        item["baseline"] = outcome(clip, trace["baseline"])
        for family, cutoff in setting.items():
            raw = triggers(trace["values"], votes, cutoff, family)
            if family == "hybrid":
                raw = sorted(set(raw + trace["baseline"]))
            item[family] = outcome(clip, raw)
        result.append(item)
    return result


def metrics(rows, section):
    valid = [r for r in rows if section in r]
    tp, tn, fp, fn = (sum(r["fall"] == label and r[section]["hit"] == prediction for r in valid)
                       for label, prediction in ((True, True), (False, False), (False, True), (True, False)))
    delays = [r[section]["delay"] for r in valid if r[section]["delay"] is not None]
    negative_hours = sum(r["duration"] for r in valid if not r["fall"]) / 3600
    false_alerts = sum(len(r[section]["alarms"]) for r in valid if not r["fall"])
    return {"tp": tp, "tn": tn, "fp": fp, "fn": fn, "matrix": [[tn, fp], [fn, tp]],
            "precision": tp / (tp + fp) if tp + fp else None,
            "recall": tp / (tp + fn) if tp + fn else None,
            "f1": 2 * tp / (2 * tp + fp + fn) if tp + fp + fn else None,
            "fpr": fp / (tn + fp) if tn + fp else None,
            "earlyAlerts": sum(len(r[section]["early"]) for r in valid),
            "unavailable": len(rows) - len(valid), "falseAlerts": false_alerts, "negativeHours": negative_hours,
            "falseAlertsPerHour": false_alerts / negative_hours if negative_hours else None,
            "recallWilson95": interval(tp, tp + fn), "precisionWilson95": interval(tp, tp + fp),
            "fprWilson95": interval(fp, fp + tn),
            "latencyP50P95P99": np.percentile(delays, [50, 95, 99]).tolist() if delays else None}


def sources(args):
    return {p: sha(Path(__file__).with_name(p)) for p in (
        "motion_research.py", "evaluate_motion_research.py", "pose_research.py", "compare_fall_models.py")}


def train(args):
    fit_rows = list(prepare(args, {"train"}))
    validate = list(prepare(args, {"dev-validation"}))
    model, count, classes = fit(fit_rows)
    model.save(str(args.output / "motion-forest.xml"))
    trials = list(rows_with_votes(validate, model))
    baseline = metrics(score(trials, {}), "baseline")
    searches, chosen = {}, {}
    for family, cuts in FAMILIES.items():
        test = {cut: metrics(score(trials, {family: cut}), family) for cut in cuts}
        allowed = [c for c in cuts if test[c]["fp"] <= baseline["fp"] and test[c]["earlyAlerts"] <= baseline["earlyAlerts"]]
        chosen[family] = max(allowed or cuts, key=lambda c: (test[c]["f1"] or 0, -test[c]["fp"], c))
        searches[family] = test
    proposal = max(chosen, key=lambda key: (searches[key][chosen[key]]["f1"] or 0,
                                           -searches[key][chosen[key]]["fp"]))
    seal = {"seed": SEED, "developmentManifest": sha(args.manifest), "independentManifest": sha(args.independent),
            "code": sources(args), "weights": sha(args.weights), "config": sha(args.config),
            "forest": sha(args.output / "motion-forest.xml"), "thresholds": chosen,
            "selected": proposal, "trainWindows": dict(count), "classClipCounts": dict(classes),
            "baselineValidation": baseline, "search": searches, "target": METRIC_TARGET, "holdSeconds": MIN_HOLD}
    write(args.output / "sealed.json", seal)
    write(args.output / "validation-clips.json", score(trials, chosen))
    print(json.dumps(seal), flush=True)


def test(args):
    seal = read(args.output / "sealed.json")
    if (seal["independentManifest"] != sha(args.manifest) or seal["forest"] != sha(args.output / "motion-forest.xml")
            or seal["code"] != sources(args) or seal["weights"] != sha(args.weights) or seal["config"] != sha(args.config)):
        raise ValueError("Frozen model, manifests or source differ")
    model = cv2.ml.RTrees_load(str(args.output / "motion-forest.xml"))
    data = score(list(rows_with_votes(prepare(args, {"independent"}), model)), seal["thresholds"])
    groups = {"overall": data}
    for key in ("camera", "lighting", "dataset", "subject", "action"):
        for tag in sorted({str(row.get(key, "unknown")) for row in data}):
            groups[f"{key}/{tag}"] = [r for r in data if str(r.get(key, "unknown")) == tag]
    groups["withPoseLoss"] = [r for r in data if (r.get("poseLostRatio") or 0) >= .10]
    groups["lessPoseLoss"] = [r for r in data if (r.get("poseLostRatio") or 0) < .10]
    summary = {key: {model: metrics(clips, model) for model in ("baseline", *seal["thresholds"])}
               for key, clips in groups.items()}
    selected = summary["overall"][seal["selected"]]
    baseline = summary["overall"]["baseline"]
    mandatory = (selected, summary["dataset/CAUCAFall-v5"][seal["selected"]])
    promote = (all((cohort[key] or 0) >= METRIC_TARGET for cohort in mandatory
                   for key in ("precision", "recall", "f1"))
               and selected["tp"] > baseline["tp"] and selected["fp"] <= baseline["fp"]
               and selected["earlyAlerts"] <= baseline["earlyAlerts"] and not selected["unavailable"]
               and len({str(r.get("subject")) for r in data}) >= 3)
    report = {"selected": seal["selected"], "promote": promote, "metrics": summary, "clips": data}
    write(args.output / "independent-results.json", report)
    print(json.dumps({"selected": seal["selected"], "promote": promote, **summary["overall"]}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("features", "train", "test"))
    for name in ("manifest", "independent", "cache", "traces", "output", "weights", "config"):
        parser.add_argument("--" + name, type=Path)
    parser.add_argument("--split", nargs="+", default=["train", "dev-validation"])
    parser.add_argument("--start", type=int, default=0)
    parser.add_argument("--shards", type=int, default=1)
    args = parser.parse_args()
    if args.mode == "features":
        cache_windows(args, set(args.split))
    else:
        args.output.mkdir(parents=True, exist_ok=True)
        (train if args.mode == "train" else test)(args)


if __name__ == "__main__":
    main()
