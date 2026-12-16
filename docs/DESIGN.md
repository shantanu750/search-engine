# Design
Schema: see backend/src/main/resources/db/migration/V1__schema.sql (inverted index in Oracle, BM25 computed in Java).

## API
Public: GET /api/v1/search?q=&page=&size=&domain=&sort=&engine=oracle|lucene|oracletext
        GET /api/v1/suggest?q=   POST /api/v1/search/click   GET /api/v1/search/similar/{pageId}
        GET /api/v1/pages/{id}/cached
Auth: POST /api/v1/auth/register | login | refresh
User: GET/POST/DELETE /api/v1/bookmarks   GET /api/v1/me/history
Admin (ADMIN role): CRUD /api/v1/admin/sources, POST /api/v1/admin/crawl/{sourceId}/start|stop,
  GET /api/v1/admin/crawl/jobs, GET /api/v1/admin/crawl/queue/stats,
  POST /api/v1/admin/index/rebuild, POST /api/v1/admin/pagerank/run,
  POST /api/v1/admin/eval/run, GET /api/v1/admin/stats

## Batches
1 Foundation: docker, Flyway, skeleton, entities, React scaffold
2 Crawler: Jsoup, thread pool, persistent crawl_queue, robots.txt, URL normalizer, retries
3 Indexing: tokenizer, stop words, stemmer, term/posting/posting_position, index_stats
4 Search API: BM25 behind SearchEngine, title boost, pagination, snippets
5 Frontend: results page, highlighting, debounced autocomplete, filters
6 Platform: JWT auth, bookmarks, click logging, Redis cache, rate limiting, PageRank
7 Advanced queries: phrase search, boolean operators, did-you-mean
8 Engines + eval: Lucene, Oracle Text, 30 judged queries, MRR/nDCG, Prometheus/Grafana
9 Ship: 50K+ pages, k6 load test, README with diagram, deploy, demo video
