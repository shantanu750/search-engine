# Custom Full-Stack Search Engine

A full-stack web search engine built from scratch with **Java 21**, **Spring Boot 4.2**, **Oracle XE 21c**, **Redis 7**, **Apache Lucene 9.12**, and **React + Vite**.

## Architecture

```mermaid
flowchart LR
    C[Multi-Threaded Jsoup Crawler] -->|HTML + Links| P[(Oracle<br/>page + page_link)]
    P -->|JDBC Batching| I[InvertedIndexer<br/>Tokenizer + Porter Stemmer]
    I --> IDX[(Oracle<br/>term + posting + posting_position)]
    P -->|Power Iteration| PR[PageRankService]
    PR --> P

    UI[React + Vite UI<br/>:5174] --> API[Spring Boot API<br/>:8082]
    API --> RL[Redis Rate Limiter<br/>+ 5m Search Cache]
    RL --> SE{SearchEngine Interface}
    SE -->|Primary| OE[OracleIndexEngine<br/>2-Phase BM25 + PageRank + Phrase/Exclude]
    SE -->|Benchmark| LE[LuceneEngine<br/>Apache Lucene 9.12]
    OE --> IDX
    EVAL[EvaluationService<br/>nDCG@10 + MRR + p95] --> SE
```

## Key Features

* **Resumable Multi-Threaded Crawler:** Jsoup fetcher (strips `script`, `style`, `noscript`, `template`, `nav`, `footer`, `svg`, `[hidden]` from body text while preserving link discovery), `robots.txt` compliance, SHA-256 content deduplication, and atomic Oracle CAS frontier (`crawl_queue`).
* **Custom Oracle Inverted Index:** Pure-Java tokenizer + Porter Stemmer, `JdbcTemplate.batchUpdate` + Oracle `MERGE INTO`, and positional postings (`posting_position`).
* **Two-Phase Okapi BM25 + PageRank:** Phase 1 scores narrow posting/page metadata (`term_freq`, `doc_freq`, `doc_length`, `in_title`, `pagerank`) in Java; Phase 2 hydrates `CLOB` bodies only for the winning page slice.
* **Advanced Query Syntax:**
  * **Exact Phrase Search (`"spring boot"`):** Verifies term adjacency using `posting_position` with 900-ID chunked `IN` clauses for Oracle compatibility.
  * **Negative Term Filtering (`-gradle`):** Excludes matching pages before final ranking.
* **Redis Caching & Rate Limiting:** Fail-open 5-minute search cache-aside (`SearchCacheService`) and per-IP fixed-window rate limiter (`60 req/min`, returning `429 Too Many Requests`).
* **Stateless Auth, Bookmarks & Click Logging:** HS256 JWT authentication (`/api/v1/auth/register`, `/login`, `/me`), BCrypt password hashing, per-user bookmarks (`/api/v1/bookmarks`), and click rank tracking (`/api/v1/clicks`).
* **React + Vite UI (`:5174`):** Debounced autocomplete (`200ms` + `AbortController`), domain/language filters, phrase/exclude-aware snippet highlighting, JWT Sign-in/Register modal, per-result `Save` toggles, Bookmarks drawer, and click logging.

## Benchmarks & Corpus Stats

* **Indexed Corpus:** 400 pages (`docs.spring.io` + `redis.io`), average document length `1,689` tokens.
* **PageRank:** 400 pages, **45,885 link edges** converged in **129 ms**.

### IR Evaluation (30 Judged Queries, 150 Judgments, k = 10)

| Engine | nDCG@10 | MRR | p50 Latency | p95 Latency |
|---|---:|---:|---:|---:|
| `oracle_bm25` (Custom) | 0.9807 | 1.00 | 86 ms | 107 ms |
| `lucene_bm25` (Baseline) | 0.8450 | 0.92 | 12 ms | 27 ms |

### k6 Load Test (`docs/loadtest.js` — 25 VUs, 60s, 3,842 Requests @ 63.9 req/s)

| Metric | Result | Notes |
|---|---:|---|
| **Served `200 OK` Search Latency** | **6.78 ms p50** / **53.79 ms p95** | 15.09 ms avg, 94.86 ms max (Redis cache + 2-phase Oracle) |
| **Rate-Limited (`429`) Latency** | **2.48 ms p50** / **3.37 ms p95** | 3,782 of 3,842 requests rejected at Redis edge |
| **Rate Limiter Enforcement** | **60 / 60 req/min** | Exact 60 `200 OK` served under 25 concurrent VUs |

## Quick Start

```bash
docker compose -f docker/docker-compose.yml up -d
cd backend && ./mvnw spring-boot:run
cd frontend && npm install && npm run dev
```
