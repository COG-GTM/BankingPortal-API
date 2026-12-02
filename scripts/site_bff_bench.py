#!/usr/bin/env python3
"""Latency benchmark for the public-site BFF (/api/site/home and /api/site/simulador).

Same procedure for every run: warm-up requests are discarded, then N measured requests per
endpoint from C concurrent clients, with a fixed-seed mix of simulator inputs. Reports
p50/p95/p99 client-side latency, mean gzip-negotiated payload size and mean SQL statements
per request (X-Db-Queries header).

Usage: python3 scripts/site_bff_bench.py [--base http://localhost:8180] [-n 400] [-c 8] [--json out.json]
"""
import argparse
import json
import random
import statistics
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor

SEGMENTS = ["varejo", "varejo", "varejo", "prime", "empresas"]
SIM_INPUTS = [
    (m, v, p)
    for m, terms in (("pessoal", (12, 24, 36, 48)), ("consignado", (24, 48, 72, 96)), ("veiculo", (12, 24, 36, 48, 60)))
    for v in (5000, 10000, 20000, 35000, 50000)
    for p in terms
]


def fetch(url):
    req = urllib.request.Request(url, headers={"Accept-Encoding": "gzip", "Accept": "application/json"})
    start = time.perf_counter()
    with urllib.request.urlopen(req, timeout=30) as resp:
        body = resp.read()
        status = resp.status
        queries = int(resp.headers.get("X-Db-Queries", "0"))
    elapsed_ms = (time.perf_counter() - start) * 1000
    if status != 200:
        raise RuntimeError(f"{url} -> {status}")
    return elapsed_ms, len(body), queries


def percentile(values, pct):
    ordered = sorted(values)
    k = (len(ordered) - 1) * pct / 100
    lo, hi = int(k), min(int(k) + 1, len(ordered) - 1)
    return ordered[lo] + (ordered[hi] - ordered[lo]) * (k - lo)


def run(name, urls, concurrency):
    with ThreadPoolExecutor(max_workers=concurrency) as pool:
        results = list(pool.map(fetch, urls))
    lat = [r[0] for r in results]
    return {
        "endpoint": name,
        "requests": len(lat),
        "p50_ms": round(percentile(lat, 50), 1),
        "p95_ms": round(percentile(lat, 95), 1),
        "p99_ms": round(percentile(lat, 99), 1),
        "mean_bytes": round(statistics.mean(r[1] for r in results)),
        "mean_db_queries": round(statistics.mean(r[2] for r in results), 1),
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://localhost:8180")
    ap.add_argument("-n", type=int, default=400)
    ap.add_argument("-c", type=int, default=8)
    ap.add_argument("--warmup", type=int, default=20)
    ap.add_argument("--seed", type=int, default=42)
    ap.add_argument("--json")
    args = ap.parse_args()

    rnd = random.Random(args.seed)
    home = [f"{args.base}/api/site/home?segmento={rnd.choice(SEGMENTS)}" for _ in range(args.n)]
    sim = [
        f"{args.base}/api/site/simulador?modalidade={m}&valor={v}&prazo={p}"
        for m, v, p in (rnd.choice(SIM_INPUTS) for _ in range(args.n))
    ]

    cold_home = fetch(f"{args.base}/api/site/home?segmento=varejo")[0]
    cold_sim = fetch(f"{args.base}/api/site/simulador?modalidade=pessoal&valor=10000&prazo=24")[0]
    if args.warmup > 0:
        run("warmup", home[: args.warmup] + sim[: args.warmup], args.c)

    report = {
        "params": {"n": args.n, "concurrency": args.c, "warmup": args.warmup, "seed": args.seed},
        "first_request_ms": {"home": round(cold_home, 1), "simulador": round(cold_sim, 1)},
        "results": [run("GET /api/site/home", home, args.c), run("GET /api/site/simulador", sim, args.c)],
    }
    print(f"first request: home {report['first_request_ms']['home']} ms, simulador {report['first_request_ms']['simulador']} ms")
    print(f"{'endpoint':28} {'n':>5} {'p50 ms':>9} {'p95 ms':>9} {'p99 ms':>9} {'bytes':>8} {'queries':>8}")
    for r in report["results"]:
        print(f"{r['endpoint']:28} {r['requests']:>5} {r['p50_ms']:>9} {r['p95_ms']:>9} {r['p99_ms']:>9} "
              f"{r['mean_bytes']:>8} {r['mean_db_queries']:>8}")
    if args.json:
        with open(args.json, "w") as f:
            json.dump(report, f, indent=2)


if __name__ == "__main__":
    main()
