"""Analyse a k6 CSV export + cluster samples and write per-phase results.

    python infra/load-tests/analyze.py --k6 k6.csv --samples samples.csv --out results/phases.csv [--json results/summary.json]

Per phase: throughput, latency p50/p95/p99, error rate, CPU / RAM (average and max), max replicas per deployment.
Also: scaling time (first replica increase after the phase start) and recovery time (time after the end of the
overload phase until p95 < 2 s and errors < 5 % in a 10 s window).
"""

from __future__ import annotations

import argparse
import csv
import json
import statistics
from collections import defaultdict
from pathlib import Path


def pct(values, q):
    if not values:
        return float("nan")
    s = sorted(values)
    return s[min(len(s) - 1, int(round(q * (len(s) - 1))))]


def phase_of(extra: str) -> str:
    for part in (extra or "").split("&"):
        if part.startswith("phase="):
            return part.split("=", 1)[1]
    return ""


def load_k6(path):
    reqs = []  # (ts, phase, duration_ms, failed)
    with open(path, newline="", encoding="utf-8") as fh:
        for row in csv.DictReader(fh):
            if row["metric_name"] != "http_req_duration":
                continue
            status = row.get("status", "")
            failed = not (status.startswith("2"))
            reqs.append((float(row["timestamp"]), phase_of(row.get("extra_tags", "")) or row.get("scenario", ""),
                         float(row["metric_value"]), failed))
    return reqs


def load_samples(path):
    out = []
    with open(path, newline="", encoding="utf-8") as fh:
        for row in csv.DictReader(fh):
            out.append(row)
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--k6", required=True)
    ap.add_argument("--samples", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--json")
    args = ap.parse_args()

    reqs = load_k6(args.k6)
    samples = load_samples(args.samples)
    by_phase = defaultdict(list)
    for r in reqs:
        by_phase[r[1]].append(r)
    bounds = {p: (min(x[0] for x in v), max(x[0] for x in v)) for p, v in by_phase.items()}

    # cluster samples -> phase by timestamp
    def sample_phase(ts):
        for p, (a, b) in bounds.items():
            if a - 2 <= ts <= b + 2:
                return p
        return ""

    deployments = sorted({k[len("replicas_"):] for k in (samples[0].keys() if samples else []) if k.startswith("replicas_")})
    rows, summary = [], {}
    order = ["normal", "high", "overload", "recovery", "steady"]
    for p in sorted(by_phase, key=lambda x: order.index(x) if x in order else 99):
        data = by_phase[p]
        a, b = bounds[p]
        dur = max(b - a, 1)
        lat = [d[2] for d in data]
        errors = sum(1 for d in data if d[3])
        ps = [s for s in samples if sample_phase(float(s["epoch"])) == p]
        row = {
            "phase": p, "duration_s": round(dur), "requests": len(data), "throughput_rps": round(len(data) / dur, 2),
            "p50_ms": round(pct(lat, 0.50), 1), "p95_ms": round(pct(lat, 0.95), 1), "p99_ms": round(pct(lat, 0.99), 1),
            "error_rate_pct": round(100 * errors / len(data), 2),
            "cpu_avg_m": round(statistics.mean(float(s["cpu_m"]) for s in ps), 0) if ps else "",
            "cpu_max_m": round(max(float(s["cpu_m"]) for s in ps), 0) if ps else "",
            "mem_avg_mi": round(statistics.mean(float(s["mem_mi"]) for s in ps), 0) if ps else "",
            "mem_max_mi": round(max(float(s["mem_mi"]) for s in ps), 0) if ps else "",
        }
        for d in deployments:
            row[f"max_replicas_{d}"] = max((int(s[f"replicas_{d}"]) for s in ps if s.get(f"replicas_{d}", "") != ""), default="")
        rows.append(row)
    summary["phases"] = rows

    # scaling time: first increase of replicas for any scalable deployment after the high phase starts
    if "high" in bounds and samples:
        t0 = bounds["high"][0]
        base = {d: int(next((s[f"replicas_{d}"] for s in samples if float(s["epoch"]) >= t0 - 5), 0) or 0) for d in deployments}
        times = {}
        for s in samples:
            ts = float(s["epoch"])
            if ts < t0:
                continue
            for d in deployments:
                v = s.get(f"replicas_{d}", "")
                if v != "" and int(v) > base[d] and d not in times:
                    times[d] = round(ts - t0)
        summary["scaling_time_s_after_high_start"] = times

    # recovery time after overload
    if "overload" in bounds and "recovery" in bounds:
        end_over = bounds["overload"][1]
        windows = defaultdict(list)
        for ts, p, d, f in reqs:
            if ts >= end_over:
                windows[int((ts - end_over) // 10)].append((d, f))
        rec = None
        for w in sorted(windows):
            lat = [x[0] for x in windows[w]]
            err = sum(1 for x in windows[w] if x[1]) / len(windows[w])
            if pct(lat, 0.95) < 2000 and err < 0.05:
                rec = w * 10
                break
        summary["recovery_time_s_after_overload_end"] = rec

    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    with open(args.out, "w", newline="", encoding="utf-8") as fh:
        writer = csv.DictWriter(fh, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)
    if args.json:
        Path(args.json).write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
