# Custom Full-Stack Search Engine

A production-style web search engine built from scratch with **Java 21**, **Spring Boot 4.2**, **Oracle XE 21c**, **Redis 7**, **Apache Lucene 9.12**, and **React + Vite**, scaled and benchmarked on **27,208 crawled technical documentation pages**.

## Architecture

```mermaid
flowchart LR
    C[Multi-Threaded Jsoup Crawler<br/>path_prefix + robots.txt] -->|HTML + Links| P[(Oracle XE 21c<br/>page + page_link)]
    P -->|Resumable JDBC Batching| I[InvertedIndexer<br/>Tokenizer + Porter Stemmer]
    I --> IDX[(Oracle IOTs<br/>term + posting + posting_position)]
    P -->|Power Iteration| PR[PageRankService<br/>1.35M edges]
    PR --> P

    UI[React + Vite UI<br/>:5174] --> API[Spring Boot API<br/>:8082 + ROLE_ADMIN JWT]
    API --> RL[Redis Rate Limiter<br/>+ 5m Search Cache]
    RL --> SE{SearchEngine Interface}
    SE -->|Primary| OE[OracleIndexEngine<br/>2-Phase BM25 + PageRank + SQL Phrase Join]
    SE -->|Baseline| LE[LuceneEngine<br/>Apache Lucene 9.12]
    OE --> IDX
    EVAL[EvaluationService<br/>nDCG@10 + MRR + P@5] --> SE
```

## Key Features

- **Focused, Resumable Multi-Threaded Crawler:** Jsoup fetcher (strips boilerplate tags while preserving link discovery), `robots.txt` + per-host politeness throttling, optional boundary-safe `path_prefix` scoping (Flyway `V2`), SHA-256 content deduplication, and atomic Oracle CAS frontier (`crawl_queue`).
- **Resumable Custom Oracle Inverted Index:** Pure-Java tokenizer + Porter Stemmer, `TransactionTemplate`-wrapped `JdbcTemplate.batchUpdate` + Oracle `MERGE INTO`, `ReentrantLock`-serialized incremental batching (`/api/v1/admin/index/incremental`), and compressed positional IOTs (`posting_position`).
- **Optimized Two-Phase Okapi BM25 + PageRank:**
  - **Flyway `V3` Scale Indexes:** Indexed `page.domain` column, covering score index (`page_id, is_deleted, doc_length, pagerank, domain, lang`), and posting impact index.
  - **Query Engine:** JDBC `fetchSize=2000`, SQL-pushed rarest-term-first phrase self-joins on `posting_position`, negative term filtering (`-term`), and top-K min-heap (`PriorityQueue`) selection before hydrating `CLOB` bodies for the winning page slice.
- **Role-Based Security & Observability:** `/api/v1/admin/**` locked to `ROLE_ADMIN`, fail-fast HS256 JWT secret validation, env-driven admin bootstrap, BCrypt password hashing, Redis fail-open 5-minute search cache, and per-IP rate limiting (`60 req/min`, returning `429`).
- **React + Vite UI (`:5174`):** Debounced autocomplete (`200ms` + `AbortController`), domain/language filters, phrase/exclude-aware snippet highlighting, JWT Sign-in/Register modal, per-result bookmarks, and click rank logging.

## Scale & Corpus Metrics (Oracle XE 21c)

| Metric | Measured Value |
|---|---:|
| **Indexed Corpus** | **27,208 pages** across 5 domains (`docs.spring.io`, `docs.oracle.com`, `docs.docker.com`, `lucene.apache.org`, `maven.apache.org`) |
| **Average Document Length** | **557.8 tokens** |
| **Oracle `SEARCH` Schema Size** | **0.848 GB** / 12.0 GB XE cap (7.1% used) |
| **PageRank Convergence** | **5.65 s** over **27,208 pages** and **1,353,703 link edges** |
| **Lucene Baseline Rebuild** | **32.02 s** for **27,208 documents** |

## Query Latency Optimization (35 Uncached Queries, 27,208 Pages)

All benchmarks flush Redis before each query (`scripts/bench_scale.py`, saved in `docs/bench/before.json` and `docs/bench/after.json`). Ranking verified **30/30 exact top-10 order match** (`100.0%` overlap).

| Query Category | p50 Before -> After | p95 Before -> After | p99 Before -> After | p95 Speedup |
|---|---:|---:|---:|---:|
| **Single-Term** (8) | 51.7 -> 35.7 ms | 246.6 -> 99.8 ms | 246.6 -> 99.8 ms | **2.5x** |
| **Multi-Term** (8) | 114.9 -> 60.0 ms | 225.9 -> 121.8 ms | 225.9 -> 121.8 ms | **1.9x** |
| **Exact Phrase** (6) | 313.4 -> 42.7 ms | 1,867.9 -> 119.3 ms | 1,867.9 -> 119.3 ms | **15.7x** |
| **Domain-Filtered** (5) | 129.0 -> 39.4 ms | 311.6 -> 95.2 ms | 311.6 -> 95.2 ms | **3.3x** |
| **Common Words** (8) | 106.8 -> 65.1 ms | 181.0 -> 153.0 ms | 181.0 -> 153.0 ms | **1.2x** |
| **OVERALL (35 uncached)** | **128.2 -> 58.4 ms** | **527.7 -> 121.8 ms** | **1,867.9 -> 153.0 ms** | **4.3x** |
| **Peak JVM Heap** | **306.5 -> 126.5 MB** | — | — | **-58.7%** |

## IR Evaluation (50 Pooled Queries, 411 Judgments, 27,208 Pages)

Depth-5 pooled evaluation across all 5 domains (`scripts/eval_50.py`, saved in `docs/eval/eval_50_report.json`):

| Engine | Queries | nDCG@10 | MRR | P@5 | p50 Latency | p95 Latency |
|---|---:|---:|---:|---:|---:|---:|
| **`oracle_bm25` (Custom BM25 + PageRank)** | 50 | **0.7639** | **1.0000** | **0.9400** | 51 ms | 83 ms |
| **`lucene_bm25` (Apache Lucene 9.12)** | 50 | 0.7570 | 0.9517 | 0.8560 | **7 ms** | **21 ms** |

## Quick Start

```bash
# 1. Start Oracle XE 21c + Redis 7
docker compose -f docker/docker-compose.yml up -d

# 2. Configure local dev admin credentials (never committed)
cat <<'EOF' > ~/.search-engine.env
SPRING_PROFILES_ACTIVE=dev
ADMIN_EMAIL=admin@search.local
ADMIN_PASSWORD=ChangeMeStrongPass123!
EOF
chmod 600 ~/.search-engine.env

# 3. Start Spring Boot backend (:8082)
set -a && source ~/.search-engine.env && set +a
cd backend && ./mvnw spring-boot:run

# 4. Start React + Vite frontend (:5174)
cd frontend && npm install && npm run dev
```
