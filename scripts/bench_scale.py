#!/usr/bin/env python3
"""Uncached latency, JVM heap, top-10 stability, and k6 benchmark for Task 4."""
import argparse
import json
import math
import pathlib
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path.home() / "search-engine"
BASE_URL = "http://localhost:8082"

QUERY_SUITE = {
    "single_term": [
        {"q": "actuator"},
        {"q": "flyway"},
        {"q": "dockerfile"},
        {"q": "lucene"},
        {"q": "javadoc"},
        {"q": "maven"},
        {"q": "tomcat"},
        {"q": "servlet"},
    ],
    "multi_term": [
        {"q": "spring boot actuator"},
        {"q": "spring data jpa"},
        {"q": "java virtual threads"},
        {"q": "docker compose volumes"},
        {"q": "maven dependency plugin"},
        {"q": "lucene analyzer tokenizer"},
        {"q": "spring security jwt"},
        {"q": "flyway database migration"},
    ],
    "phrase": [
        {"q": '"spring boot"'},
        {"q": '"dependency injection"'},
        {"q": '"docker compose"'},
        {"q": '"inverted index"'},
        {"q": '"virtual threads"'},
        {"q": '"auto configuration"'},
    ],
    "domain_filtered": [
        {"q": "configuration", "domain": "docs.spring.io"},
        {"q": "collection", "domain": "docs.oracle.com"},
        {"q": "container", "domain": "docs.docker.com"},
        {"q": "index", "domain": "lucene.apache.org"},
        {"q": "plugin", "domain": "maven.apache.org"},
    ],
    "common_word": [
        {"q": "java"},
        {"q": "class"},
        {"q": "method"},
        {"q": "public"},
        {"q": "string"},
        {"q": "return"},
        {"q": "default"},
        {"q": "value"},
    ],
}


def flush_redis():
    subprocess.run(
        ["docker", "exec", "docker-redis-1", "redis-cli", "FLUSHDB"],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False
    )


def get_backend_pid() -> int | None:
    r = subprocess.run(["lsof", "-tiTCP:8082", "-sTCP:LISTEN"], capture_output=True, text=True)
    pids = [int(x) for x in r.stdout.split() if x.isdigit()]
    return pids[0] if pids else None


def read_jvm_heap_mb(pid: int | None) -> float | None:
    if not pid:
        return None
    r = subprocess.run(["jstat", "-gc", str(pid)], capture_output=True, text=True)
    if r.returncode != 0:
        return None
    lines = [ln.strip() for ln in r.stdout.splitlines() if ln.strip()]
    if len(lines) < 2:
        return None
    headers = lines[0].split()
    vals = lines[1].split()
    row = dict(zip(headers, vals))
    try:
        used_kb = (
            float(row.get("S0U", 0))
            + float(row.get("S1U", 0))
            + float(row.get("EU", 0))
            + float(row.get("OU", 0))
        )
        return round(used_kb / 1024.0, 1)
    except ValueError:
        return None


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    s = sorted(values)
    idx = max(0, min(len(s) - 1, math.ceil((p / 100.0) * len(s)) - 1))
    return round(s[idx], 1)


def query_api(q: str, domain: str | None = None, size: int = 10) -> tuple[float, int, dict]:
    params = {"q": q, "page": 0, "size": size}
    if domain:
        params["domain"] = domain
    url = f"{BASE_URL}/api/v1/search?{urllib.parse.urlencode(params)}"
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(url, timeout=60) as resp:
            body = json.loads(resp.read().decode("utf-8"))
            elapsed_ms = (time.perf_counter() - t0) * 1000.0
            return round(elapsed_ms, 1), resp.status, body
    except urllib.error.HTTPError as e:
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        return round(elapsed_ms, 1), e.code, {}


def fetch_judged_queries() -> list[tuple[int, str]]:
    sql = (
        "SET HEADING OFF FEEDBACK OFF PAGESIZE 0 VERIFY OFF LINESIZE 500\n"
        "ALTER SESSION SET CONTAINER = XEPDB1;\n"
        "SELECT query_id || '||' || query_text FROM search.judged_query ORDER BY query_id;\n"
        "EXIT;\n"
    )
    r = subprocess.run(
        ["docker", "exec", "-i", "docker-oracle-1", "sqlplus", "-s", "/ as sysdba"],
        input=sql, capture_output=True, text=True
    )
    out = []
    for line in r.stdout.splitlines():
        if "||" in line:
            qid, qtxt = line.split("||", 1)
            if qid.strip().isdigit():
                out.append((int(qid.strip()), qtxt.strip()))
    return out


def run_benchmark(label: str, skip_k6: bool):
    # Verify backend health
    try:
        with urllib.request.urlopen(f"{BASE_URL}/actuator/health", timeout=5) as r:
            if r.status != 200:
                raise RuntimeError(f"Health returned {r.status}")
    except Exception as e:
        sys.stderr.write(f"Backend not reachable on {BASE_URL}: {e}\n")
        sys.exit(1)

    pid = get_backend_pid()
    heap_before = read_jvm_heap_mb(pid)
    heap_samples = [h for h in [heap_before] if h is not None]

    # Warmup 1 query so JIT/connection pool is initialized, then flush cache
    query_api("spring boot")
    flush_redis()

    results_by_cat = {}
    all_latencies = []

    print(f"=== Uncached Query Benchmark ({label}) ===")
    for cat, queries in QUERY_SUITE.items():
        cat_rows = []
        cat_lats = []
        for spec in queries:
            flush_redis()
            lat_ms, status, body = query_api(spec["q"], spec.get("domain"))
            h = read_jvm_heap_mb(pid)
            if h is not None:
                heap_samples.append(h)
            total = body.get("total", 0)
            took = body.get("tookMs", body.get("latencyMs"))
            cat_rows.append({
                "q": spec["q"],
                "domain": spec.get("domain"),
                "status": status,
                "httpMs": lat_ms,
                "tookMs": took,
                "totalHits": total,
            })
            if status == 200:
                cat_lats.append(lat_ms)
                all_latencies.append(lat_ms)
        summary = {
            "count": len(cat_lats),
            "p50Ms": percentile(cat_lats, 50),
            "p95Ms": percentile(cat_lats, 95),
            "p99Ms": percentile(cat_lats, 99),
            "maxMs": round(max(cat_lats), 1) if cat_lats else 0.0,
            "queries": cat_rows,
        }
        results_by_cat[cat] = summary
        print(
            f"  {cat:16} n={summary['count']:2d}  "
            f"p50={summary['p50Ms']:6.1f} ms  p95={summary['p95Ms']:6.1f} ms  "
            f"p99={summary['p99Ms']:6.1f} ms  max={summary['maxMs']:6.1f} ms"
        )

    overall = {
        "count": len(all_latencies),
        "p50Ms": percentile(all_latencies, 50),
        "p95Ms": percentile(all_latencies, 95),
        "p99Ms": percentile(all_latencies, 99),
        "maxMs": round(max(all_latencies), 1) if all_latencies else 0.0,
    }
    heap_after = read_jvm_heap_mb(pid)
    if heap_after is not None:
        heap_samples.append(heap_after)
    heap_info = {
        "pid": pid,
        "beforeMb": heap_before,
        "peakMb": max(heap_samples) if heap_samples else None,
        "afterMb": heap_after,
    }
    print(
        f"  {'OVERALL':16} n={overall['count']:2d}  "
        f"p50={overall['p50Ms']:6.1f} ms  p95={overall['p95Ms']:6.1f} ms  "
        f"p99={overall['p99Ms']:6.1f} ms  max={overall['maxMs']:6.1f} ms"
    )
    print(f"  JVM Heap (MB): before={heap_info['beforeMb']} peak={heap_info['peakMb']} after={heap_info['afterMb']}")

    # Snapshot top-10 pageIds for all judged queries
    judged = fetch_judged_queries()
    judged_top10 = {}
    for qid, qtxt in judged:
        flush_redis()
        _, status, body = query_api(qtxt, size=10)
        items = body.get("results") or body.get("items") or []
        ids = [it.get("pageId") or it.get("id") for it in items]
        judged_top10[str(qid)] = {"query": qtxt, "status": status, "top10": ids}
    print(f"  Snapshotted top-10 results for {len(judged_top10)} judged queries.")

    # Run k6 load test
    k6_output = ""
    if not skip_k6:
        print("\n=== Running k6 load test (docs/loadtest.js) ===")
        flush_redis()
        kr = subprocess.run(
            ["k6", "run", str(ROOT / "docs/loadtest.js")],
            cwd=ROOT, capture_output=True, text=True
        )
        k6_output = (kr.stdout + "\n" + kr.stderr).strip()
        for line in k6_output.splitlines():
            if any(k in line for k in ("http_req_duration", "http_req_failed", "http_reqs", "status is 200", "has results", "thresholds")):
                print(" ", line.strip())

    out_path = ROOT / "docs/bench" / f"{label}.json"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "label": label,
        "timestamp": time.strftime("%Y-%m-%dT%H:%M:%S"),
        "overall": overall,
        "categories": results_by_cat,
        "jvmHeapMb": heap_info,
        "judgedTop10": judged_top10,
        "k6Summary": k6_output[-2500:],
    }
    out_path.write_text(json.dumps(payload, indent=2) + "\n")
    print(f"\nSaved benchmark to {out_path.relative_to(ROOT)}")


def compare_runs(before_path: pathlib.Path, after_path: pathlib.Path):
    b = json.loads(before_path.read_text())
    a = json.loads(after_path.read_text())
    print("=== Before vs After (Uncached Latency) ===")
    for cat in list(b["categories"].keys()) + ["OVERALL"]:
        bs = b["overall"] if cat == "OVERALL" else b["categories"][cat]
        as_ = a["overall"] if cat == "OVERALL" else a["categories"][cat]
        print(
            f"  {cat:16} p50: {bs['p50Ms']:6.1f} -> {as_['p50Ms']:6.1f} ms | "
            f"p95: {bs['p95Ms']:6.1f} -> {as_['p95Ms']:6.1f} ms | "
            f"p99: {bs['p99Ms']:6.1f} -> {as_['p99Ms']:6.1f} ms"
        )
    print(f"  JVM Heap peak (MB): {b['jvmHeapMb']['peakMb']} -> {a['jvmHeapMb']['peakMb']}")

    exact = 0
    overlaps = []
    diffs = []
    for qid, bq in b["judgedTop10"].items():
        aq = a["judgedTop10"].get(qid, {})
        bt = bq.get("top10", [])
        at = aq.get("top10", [])
        if bt == at:
            exact += 1
        else:
            diffs.append((qid, bq["query"], bt, at))
        if bt:
            ov = len(set(bt) & set(at)) / len(bt)
            overlaps.append(ov)
    avg_ov = (sum(overlaps) / len(overlaps) * 100.0) if overlaps else 100.0
    print(f"  Judged Top-10 Stability: {exact}/{len(b['judgedTop10'])} exact order match, avg set overlap={avg_ov:.1f}%")
    for qid, qtxt, bt, at in diffs[:5]:
        print(f"    diff qid={qid} ({qtxt}): before={bt[:5]} after={at[:5]}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--label", default="before", help="Output label (before / after)")
    ap.add_argument("--skip-k6", action="store_true")
    ap.add_argument("--compare", action="store_true", help="Compare docs/bench/before.json and after.json")
    args = ap.parse_args()
    if args.compare:
        compare_runs(ROOT / "docs/bench/before.json", ROOT / "docs/bench/after.json")
    else:
        run_benchmark(args.label, args.skip_k6)
