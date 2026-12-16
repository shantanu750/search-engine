# Search Engine Project
Java 21, Spring Boot, Oracle XE (service XEPDB1, user search/search123), React (Vite), Redis.
Package root: com.shantanu.search. Backend in backend/, frontend in frontend/.

## Rules
- Read docs/DESIGN.md first. Build ONE batch at a time; never touch other batches.
- All schema changes go through new Flyway migrations (V2__, V3__...). Never edit V1 after it has run.
- Search logic sits behind the SearchEngine interface.
- Write tests with each feature. Explain any non-obvious code.
- I hand-write the core pieces (BM25 scorer, tokenizer, URL frontier). Generate boilerplate around them.

## Current state
Batch 1 skeleton exists: Flyway V1 schema, SecurityConfig (permitAll for now), stub /api/v1/search,
docker-compose, React search page. Missing from Batch 1: JPA entities and tests.

## Ports (an older project, RedisX, runs in Docker on this Mac: never stop or change it)
Oracle 1522, backend 8081, frontend 5174, Redis 6379. Avoid 1521, 6380, 8080, 5173.
