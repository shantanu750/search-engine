#!/usr/bin/env python3
"""50-query depth-5 pooled evaluation: Oracle BM25+PageRank vs Lucene BM25 on 27K pages."""
import argparse
import json
import os
import pathlib
import re
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path.home() / "search-engine"
ENV_FILE = pathlib.Path.home() / ".search-engine.env"
BASE_URL = os.environ.get("SEARCH_API_URL", "http://localhost:8082")

QUERIES_50 = [
    # Spring Boot (10)
    ("spring boot actuator health", "docs.spring.io"),
    ("spring security jwt authentication", "docs.spring.io"),
    ("spring data jpa repository", "docs.spring.io"),
    ("spring boot auto configuration", "docs.spring.io"),
    ("embedded tomcat server port", "docs.spring.io"),
    ("spring boot flyway migration", "docs.spring.io"),
    ("spring boot caching redis", "docs.spring.io"),
    ("spring boot logging configuration", "docs.spring.io"),
    ("spring boot externalized configuration properties", "docs.spring.io"),
    ("spring boot micrometer metrics", "docs.spring.io"),
    # Java 21 (10)
    ("java virtual threads executor", "docs.oracle.com"),
    ("java stream collect groupingby", "docs.oracle.com"),
    ("java completablefuture async", "docs.oracle.com"),
    ("java concurrent hashmap", "docs.oracle.com"),
    ("java record pattern matching", "docs.oracle.com"),
    ("java optional orelsethrow", "docs.oracle.com"),
    ("java httpclient send async", "docs.oracle.com"),
    ("java nio files readstring", "docs.oracle.com"),
    ("java reentrantlock condition", "docs.oracle.com"),
    ("java sequenced collection", "docs.oracle.com"),
    # Docker (10)
    ("docker compose volumes", "docs.docker.com"),
    ("dockerfile multi stage build", "docs.docker.com"),
    ("docker bridge network", "docs.docker.com"),
    ("docker buildx cache", "docs.docker.com"),
    ("docker container healthcheck", "docs.docker.com"),
    ("docker engine storage driver", "docs.docker.com"),
    ("docker compose depends on", "docs.docker.com"),
    ("docker bind mount permissions", "docs.docker.com"),
    ("docker image layers", "docs.docker.com"),
    ("docker rootless mode", "docs.docker.com"),
    # Lucene (10)
    ("lucene bm25 similarity", "lucene.apache.org"),
    ("lucene standard analyzer", "lucene.apache.org"),
    ("lucene indexwriter commit", "lucene.apache.org"),
    ("lucene boolean query", "lucene.apache.org"),
    ("lucene directory fsdirectory", "lucene.apache.org"),
    ("lucene tokenstream filter", "lucene.apache.org"),
    ("lucene indexsearcher topdocs", "lucene.apache.org"),
    ("lucene phrase query slop", "lucene.apache.org"),
    ("lucene docvalues field", "lucene.apache.org"),
    ("lucene merge policy", "lucene.apache.org"),
    # Maven (10)
    ("maven dependency scope", "maven.apache.org"),
    ("maven build lifecycle phases", "maven.apache.org"),
    ("maven surefire plugin test", "maven.apache.org"),
    ("maven pom xml properties", "maven.apache.org"),
    ("maven profiles activation", "maven.apache.org"),
    ("maven multi module reactor", "maven.apache.org"),
    ("maven settings xml repository", "maven.apache.org"),
    ("maven compiler plugin release", "maven.apache.org"),
    ("maven artifact coordinates", "maven.apache.org"),
    ("maven wrapper mvnw", "maven.apache.org"),
]

STOPWORDS = {"the", "a", "an", "and", "or", "in", "on", "of", "to", "for", "with"}


def load_env():
    if ENV_FILE.exists():
        for line in ENV_FILE.read_text().splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))


def api(method: str, path: str, body=None, token: str | None = None, timeout: int = 120):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    headers = {"Accept": "application/json"}
    if data is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(BASE_URL + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8")
            return json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        sys.stderr.write(f"HTTP {e.code} {method} {path}: {e.read().decode('utf-8', 'ignore')}\n")
        sys.exit(1)


def get_admin_token() -> str:
    load_env()
    res = api("POST", "/api/v1/auth/login", {
        "email": os.environ["ADMIN_EMAIL"],
        "password": os.environ["ADMIN_PASSWORD"],
    })
    return res["token"]


def tokens(text: str) -> set[str]:
    return {t for t in re.findall(r"[a-z0-9]+", (text or "").lower()) if len(t) >= 2 and t not in STOPWORDS}


def rubric_grade(query: str, target_domain: str, item: dict) -> int:
    q_toks = tokens(query)
    if not q_toks:
        return 0
    url = (item.get("url") or "").lower()
    title = (item.get("title") or "").lower()
    snippet = (item.get("snippet") or "").lower()
    title_url_toks = tokens(title + " " + url)
    all_toks = title_url_toks | tokens(snippet)

    domain_match = target_domain.lower() in url
    tu_cov = len(q_toks & title_url_toks) / len(q_toks)
    all_cov = len(q_toks & all_toks) / len(q_toks)

    if domain_match and tu_cov >= 0.6:
        return 3
    if domain_match and (tu_cov >= 0.34 or all_cov >= 0.75):
        return 2
    if all_cov >= 0.5 or (domain_match and all_cov >= 0.34):
        return 1
    return 0


def reset_judgments_in_oracle():
    sql = (
        "ALTER SESSION SET CONTAINER = XEPDB1;\n"
        "DELETE FROM search.relevance_judgment;\n"
        "DELETE FROM search.judged_query;\n"
        "COMMIT;\nEXIT;\n"
    )
    subprocess.run(
        ["docker", "exec", "-i", "docker-oracle-1", "sqlplus", "-s", "/ as sysdba"],
        input=sql, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, text=True, check=True
    )


def precision_at_k(ranked_ids: list[int], grades: dict[int, int], k: int) -> float:
    hits = sum(1 for pid in ranked_ids[:k] if grades.get(pid, 0) >= 1)
    return hits / k


def run_eval(depth: int):
    token = get_admin_token()
    out_dir = ROOT / "docs/eval"
    out_dir.mkdir(parents=True, exist_ok=True)

    print(f"=== Pooling top-{depth} candidates from Oracle + Lucene across {len(QUERIES_50)} queries ===")
    pooled_records = []
    oracle_p5, lucene_p5 = [], []
    total_judgments = 0

    reset_judgments_in_oracle()

    for idx, (q, target_domain) in enumerate(QUERIES_50, 1):
        res = api("GET", f"/api/v1/admin/eval/pool?q={urllib.parse.quote(q)}&k={depth}", token=token)
        pool = res.get("pool", [])
        grades = {}
        graded_items = []
        for item in pool:
            pid = item["pageId"]
            g = rubric_grade(q, target_domain, item)
            grades[pid] = g
            api("POST", "/api/v1/admin/eval/judgments", {
                "queryText": q, "pageId": pid, "grade": g
            }, token=token)
            total_judgments += 1
            graded_items.append({"pageId": pid, "url": item.get("url"), "title": item.get("title"), "grade": g})

        o_ids = res.get("oracleIds", [])
        l_ids = res.get("luceneIds", [])
        oracle_p5.append(precision_at_k(o_ids, grades, 5))
        lucene_p5.append(precision_at_k(l_ids, grades, 5))
        pooled_records.append({
            "query": q,
            "targetDomain": target_domain,
            "poolSize": len(pool),
            "oracleIds": o_ids,
            "luceneIds": l_ids,
            "judgments": graded_items,
        })
        if idx % 10 == 0:
            print(f"  Processed {idx}/{len(QUERIES_50)} queries ({total_judgments} judgments saved)...")

    print("\n=== Running GET /api/v1/admin/eval/compare?k=10 ===")
    cmp10 = api("GET", "/api/v1/admin/eval/compare?k=10", token=token, timeout=300)

    mean_o_p5 = round(sum(oracle_p5) / len(oracle_p5), 4)
    mean_l_p5 = round(sum(lucene_p5) / len(lucene_p5), 4)

    for eng in cmp10.get("engines", []):
        p5 = mean_o_p5 if eng["engine"] == "oracle_bm25" else mean_l_p5
        eng["precisionAt5"] = p5
        print(
            f"  {eng['engine']:12} q={eng['queriesEvaluated']:2d}  "
            f"nDCG@10={eng['ndcgAtK']:.4f}  MRR={eng['mrr']:.4f}  P@5={p5:.4f}  "
            f"p50={eng['p50LatencyMs']}ms  p95={eng['p95LatencyMs']}ms"
        )

    report = {
        "timestamp": time.strftime("%Y-%m-%dT%H:%M:%S"),
        "corpusPages": 27208,
        "queryCount": len(QUERIES_50),
        "poolDepth": depth,
        "totalJudgments": total_judgments,
        "comparisonAt10": cmp10,
        "queries": pooled_records,
    }
    report_path = out_dir / "eval_50_report.json"
    report_path.write_text(json.dumps(report, indent=2) + "\n")
    print(f"\nSaved full 50-query evaluation report to {report_path.relative_to(ROOT)}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--depth", type=int, default=5)
    args = ap.parse_args()
    run_eval(args.depth)
