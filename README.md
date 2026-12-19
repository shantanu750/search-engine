# Custom Full-Stack Search Engine (Java 21 + Oracle + Redis + React)

A full-stack web search engine built from scratch in **Java 21** and **Spring Boot 4.2** with a custom inverted index stored in **Oracle Database 21c**, ranked using **Okapi BM25 + PageRank**, accelerated with **Redis** caching/rate-limiting, and benchmarked side-by-side against **Apache Lucene** on `docs.spring.io`.

## Architecture

```mermaid
flowchart LR
    C[CrawlerWorker<br/>Jsoup + ThreadPool] -->|Atomic Claim| Q[(Oracle<br/>crawl_queue)]
    C -->|Politeness| R[RobotsTxtChecker<br/>+ DomainThrottle]
    C -->|HTML + Links| P[(Oracle<br/>page + page_link)]
    P -->|JDBC Batching| I[InvertedIndexer<br/>Tokenizer + Porter Stemmer]
    I --> IDX[(Oracle<br/>term + posting + positions)]
    P -->|Power Iteration| PR[PageRankService]
    PR --> P

    UI[React + Vite UI<br/>:5174] --> API[Spring Boot API<br/>:8082]
    API --> RL[Redis Rate Limiter<br/>+ 5m Search Cache]
    RL --> SE{SearchEngine Interface}
    SE -->|Primary| OE[OracleIndexEngine<br/>2-Phase BM25 + PageRank]
    SE -->|Benchmark| LE[LuceneEngine<br/>Apache Lucene 9.12]
    OE --> IDX
    EVAL[EvaluationService<br/>nDCG@10 + MRR + p95] --> SE
```

## Benchmark: Custom Oracle BM25 vs. Apache Lucene

Evaluated on 30 Spring Boot documentation queries (150 graded relevance judgments, `k = 10`, uncached engine calls):

| Engine | Queries | nDCG@10 | MRR | p50 Latency | p95 Latency |
|---|---:|---:|---:|---:|---:|
| **Oracle BM25 + PageRank (Custom)** | 30 | 0.9807* | 1.0000 | 86 ms | 107 ms |
| **Apache Lucene 9.12 (Baseline)** | 30 | 0.8450 | 0.9200 | 12 ms | 27 ms |

*\*Note: Judgments were seeded from Oracle BM25 top-5 candidates; pooled grading across both engines removes pooling bias. With Redis cache enabled, repeat queries return in ~1 ms.*

## Key Engineering Highlights

* **Resumable Multi-Threaded Crawler:** Fixed thread pool pulling work from an Oracle-backed `UrlFrontier` via atomic compare-and-set `UPDATE ... WHERE status = 'PENDING'`, with `robots.txt` longest-match parsing and per-host `DomainThrottle`.
* **High-Throughput JDBC-Batched Indexing:** Custom `TextAnalyzer` (stop-word filter + pure-Java Porter Stemmer) writing `term`, `posting`, and `posting_position` via `JdbcTemplate.batchUpdate` and Oracle `MERGE INTO`.
* **Two-Phase BM25 Query Engine:** Phase 1 scores candidate `page_id`s using lightweight integer/float columns without touching `CLOB` bodies; Phase 2 hydrates `url`, `title`, and `content` only for the top-K slice and extracts high-density term snippets.
* **PageRank + BM25 Blending:** 20-iteration power iteration with dangling-node redistribution over `page_link` (45K+ edges computed in 159 ms), blended logarithmically with BM25.
* **Production Hardening:** Fail-open Redis cache-aside (`SearchCacheService`), Redis fixed-window IP rate limiter (`429 Too Many Requests`), stateless HS256 JWT authentication with BCrypt password hashing, bookmarks, and click logging.

## Quickstart

```bash
docker compose -f docker/docker-compose.yml up -d
cd backend && ./mvnw spring-boot:run
cd frontend && npm install && npm run dev
```

## Load Testing (k6)

```bash
brew install k6
k6 run docs/loadtest.js
```

## Tech Stack

* **Backend:** Java 21, Spring Boot 4.2, Spring Data JPA, Spring Security (HS256 JWT), Flyway, Jsoup, Apache Lucene 9.12
* **Data & Cache:** Oracle Database 21c XE, Redis 7
* **Frontend:** React, Vite, Axios
* **Testing & Benchmarking:** JUnit 5, Mockito, k6
