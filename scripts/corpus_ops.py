#!/usr/bin/env python3
"""Manage 50K-page crawl sources/jobs, progress/disk checks, and resumable indexing."""
import argparse
import json
import os
import pathlib
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path.home() / "search-engine"
STATE_FILE = ROOT / "scripts" / "crawl_state.json"
ENV_FILE = pathlib.Path.home() / ".search-engine.env"
BASE_URL = os.environ.get("SEARCH_API_URL", "http://localhost:8082")

CANDIDATE_SEEDS = [
    {"name": "spring", "seedUrl": "https://docs.spring.io/spring-boot/index.html", "domain": "docs.spring.io", "maxDepth": 6, "maxPages": 20000, "threads": 4},
    {"name": "java21", "seedUrl": "https://docs.oracle.com/en/java/javase/21/docs/api/index.html", "domain": "docs.oracle.com", "maxDepth": 5, "maxPages": 15000, "threads": 4},
    {"name": "docker", "seedUrl": "https://docs.docker.com/manuals/", "domain": "docs.docker.com", "maxDepth": 5, "maxPages": 8000, "threads": 3},
    {"name": "lucene", "seedUrl": "https://lucene.apache.org/core/9_12_0/index.html", "domain": "lucene.apache.org", "maxDepth": 5, "maxPages": 6000, "threads": 3},
    {"name": "maven", "seedUrl": "https://maven.apache.org/guides/index.html", "domain": "maven.apache.org", "maxDepth": 5, "maxPages": 5000, "threads": 3},
]


def load_env():
    if ENV_FILE.exists():
        for line in ENV_FILE.read_text().splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))


def api(method: str, path: str, body=None, token: str | None = None, timeout: int = 120):
    url = BASE_URL + path
    data = json.dumps(body).encode("utf-8") if body is not None else None
    headers = {"Accept": "application/json"}
    if data is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            return json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        msg = e.read().decode("utf-8", "ignore")
        sys.stderr.write(f"HTTP {e.code} {method} {path}: {msg}\n")
        sys.exit(1)


def get_admin_token() -> str:
    load_env()
    email = os.environ.get("ADMIN_EMAIL", "")
    password = os.environ.get("ADMIN_PASSWORD", "")
    if not email or not password:
        sys.stderr.write(
            "ADMIN_EMAIL / ADMIN_PASSWORD not set. Put them in ~/.search-engine.env or export them.\n"
        )
        sys.exit(1)
    res = api("POST", "/api/v1/auth/login", {"email": email, "password": password})
    if res.get("role") != "ADMIN":
        sys.stderr.write(f"User {email} has role={res.get('role')}, expected ADMIN.\n")
        sys.exit(1)
    return res["token"]


def load_state() -> dict:
    if STATE_FILE.exists():
        return json.loads(STATE_FILE.read_text())
    return {"jobs": []}


def save_state(state: dict):
    STATE_FILE.write_text(json.dumps(state, indent=2) + "\n")


def run_oracle_sql(sql: str) -> str:
    full = (
        "SET HEADING OFF FEEDBACK OFF PAGESIZE 0 VERIFY OFF LINESIZE 200\n"
        "ALTER SESSION SET CONTAINER = XEPDB1;\n"
        f"{sql}\nEXIT;\n"
    )
    r = subprocess.run(
        ["docker", "exec", "-i", "docker-oracle-1", "sqlplus", "-s", "/ as sysdba"],
        input=full, capture_output=True, text=True
    )
    return r.stdout.strip()


def cmd_start(args):
    token = get_admin_token()
    state = load_state()
    selected = CANDIDATE_SEEDS
    if args.only:
        names = set(args.only.split(","))
        selected = [s for s in CANDIDATE_SEEDS if s["name"] in names]

    for s in selected:
        src = api("POST", "/api/v1/admin/crawl/sources", {
            "seedUrl": s["seedUrl"],
            "domain": s["domain"],
            "maxDepth": s["maxDepth"],
        }, token=token)
        source_id = src["id"]
        job = api("POST", "/api/v1/admin/crawl/jobs/start", {
            "sourceId": source_id,
            "maxPages": s["maxPages"],
            "threads": s["threads"],
        }, token=token)
        entry = {
            "name": s["name"],
            "domain": s["domain"],
            "seedUrl": s["seedUrl"],
            "sourceId": source_id,
            "jobId": job["id"],
            "maxPages": s["maxPages"],
            "threads": s["threads"],
        }
        state["jobs"].append(entry)
        save_state(state)
        print(f"Started {s['name']}: sourceId={source_id}, jobId={job['id']}, maxPages={s['maxPages']}, threads={s['threads']}")
    print(f"Saved job state to {STATE_FILE}")


def cmd_status(_args):
    token = get_admin_token()
    state = load_state()
    print("=== Crawl Jobs ===")
    if not state["jobs"]:
        print("  (no jobs recorded in scripts/crawl_state.json)")
    for j in state["jobs"]:
        info = api("GET", f"/api/v1/admin/crawl/jobs/{j['jobId']}", token=token)
        print(
            f"  [{j['name']:7}] jobId={j['jobId']} sourceId={j['sourceId']} "
            f"status={info.get('status')} pagesFetched={info.get('pagesFetched')}/{j['maxPages']}"
        )

    print("\n=== Corpus & Index Counts (Oracle SEARCH) ===")
    counts = run_oracle_sql("""
SELECT 'valid_pages=' || COUNT(*) FROM search.page
 WHERE is_deleted = 'N' AND content IS NOT NULL AND DBMS_LOB.GETLENGTH(content) > 0;
SELECT 'unindexed_pages=' || COUNT(*) FROM search.page pg
 WHERE pg.is_deleted = 'N' AND pg.content IS NOT NULL AND DBMS_LOB.GETLENGTH(pg.content) > 0
   AND NOT EXISTS (SELECT 1 FROM search.posting p WHERE p.page_id = pg.page_id);
SELECT 'index_stats_total_docs=' || NVL(total_docs, 0) || ' avg_dl=' || ROUND(NVL(avg_doc_length, 0), 2)
  FROM search.index_stats WHERE stat_id = 1;
""")
    for line in counts.splitlines():
        if line.strip():
            print(" ", line.strip())

    print("\n=== Oracle XE User Data Size (12 GB Limit) ===")
    seg = run_oracle_sql("""
SELECT RPAD(segment_name, 24) || LPAD(ROUND(SUM(bytes)/1024/1024, 1), 8) || ' MB'
  FROM dba_segments WHERE owner = 'SEARCH'
 GROUP BY segment_name ORDER BY SUM(bytes) DESC FETCH FIRST 8 ROWS ONLY;
SELECT 'TOTAL_SEARCH_SCHEMA_GB=' || ROUND(SUM(bytes)/1024/1024/1024, 3) || ' / 12.0 GB'
  FROM dba_segments WHERE owner = 'SEARCH';
""")
    for line in seg.splitlines():
        if line.strip():
            print(" ", line.strip())

    print("\n=== Docker Disk Usage ===")
    subprocess.run(["docker", "system", "df"])


def cmd_resume(args):
    token = get_admin_token()
    state = load_state()
    for j in state["jobs"]:
        if args.job_id and j["jobId"] != args.job_id:
            continue
        info = api("GET", f"/api/v1/admin/crawl/jobs/{j['jobId']}", token=token)
        if info.get("status") in ("STOPPED", "FAILED"):
            q = urllib.parse.urlencode({"maxPages": j["maxPages"], "threads": j["threads"]})
            res = api("POST", f"/api/v1/admin/crawl/jobs/{j['jobId']}/resume?{q}", token=token)
            print(f"Resumed {j['name']} jobId={j['jobId']} -> status={res.get('status')}")
        else:
            print(f"Skipped {j['name']} jobId={j['jobId']} (status={info.get('status')})")


def cmd_stop(_args):
    token = get_admin_token()
    state = load_state()
    for j in state["jobs"]:
        res = api("POST", f"/api/v1/admin/crawl/jobs/{j['jobId']}/stop", token=token)
        print(f"Stopped {j['name']} jobId={j['jobId']} -> status={res.get('status')} pagesFetched={res.get('pagesFetched')}")


def cmd_index(args):
    token = get_admin_token()
    t0 = time.time()
    after_id = 0
    total_indexed = 0
    batch_num = 0
    print(f"=== Running Resumable Incremental Index (batchSize={args.batch_size}) ===")
    while True:
        batch_num += 1
        res = api(
            "POST",
            f"/api/v1/admin/index/incremental?batchSize={args.batch_size}&afterPageId={after_id}",
            token=token,
            timeout=600,
        )
        n = res.get("pagesIndexed", 0)
        rem = res.get("remainingUnindexed", 0)
        after_id = res.get("lastPageId", after_id)
        ms = res.get("durationMs", 0)
        total_indexed += n
        print(f"  Batch {batch_num}: +{n} pages in {ms/1000:.1f}s (total +{total_indexed}, remaining {rem}, lastPageId={after_id})")
        if n == 0 or rem == 0:
            break

    print("\n=== Refreshing doc_freq & index_stats ===")
    stats = api("POST", "/api/v1/admin/index/refresh-stats", token=token, timeout=1800)
    print("  index_stats:", stats)
    idx_elapsed = time.time() - t0
    print(f"  Total incremental index + stats time: {idx_elapsed:.1f}s")

    if not args.skip_pagerank:
        print("\n=== Running PageRank ===")
        pr = api("POST", "/api/v1/admin/index/pagerank", token=token, timeout=1800)
        print("  PageRank:", pr)

    if not args.skip_lucene:
        print("\n=== Rebuilding Lucene Baseline Index ===")
        luc = api("POST", "/api/v1/admin/eval/lucene/rebuild", token=token, timeout=1800)
        print("  Lucene:", luc)


def main():
    p = argparse.ArgumentParser(description="50K corpus crawl & index manager")
    sub = p.add_subparsers(dest="cmd", required=True)

    p_start = sub.add_parser("start", help="Create sources and start crawl jobs")
    p_start.add_argument("--only", help="Comma-separated names: spring,java21,docker,lucene,maven")
    p_start.set_defaults(func=cmd_start)

    p_status = sub.add_parser("status", help="Show job progress, DB page counts, and Oracle XE disk size")
    p_status.set_defaults(func=cmd_status)

    p_resume = sub.add_parser("resume", help="Resume STOPPED/FAILED jobs from crawl_state.json")
    p_resume.add_argument("--job-id", type=int, help="Resume only a specific job ID")
    p_resume.set_defaults(func=cmd_resume)

    p_stop = sub.add_parser("stop", help="Stop all recorded crawl jobs")
    p_stop.set_defaults(func=cmd_stop)

    p_index = sub.add_parser("index", help="Run resumable incremental indexing, PageRank, and Lucene rebuild")
    p_index.add_argument("--batch-size", type=int, default=250)
    p_index.add_argument("--skip-pagerank", action="store_true")
    p_index.add_argument("--skip-lucene", action="store_true")
    p_index.set_defaults(func=cmd_index)

    args = p.parse_args()
    args.func(args)


if __name__ == "__main__":
    main()
