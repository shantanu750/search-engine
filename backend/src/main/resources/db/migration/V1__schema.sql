CREATE TABLE app_user (
  user_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email VARCHAR2(255) UNIQUE NOT NULL,
  password_hash VARCHAR2(100) NOT NULL,
  role VARCHAR2(20) DEFAULT 'USER',
  created_at TIMESTAMP DEFAULT SYSTIMESTAMP
);

CREATE TABLE crawl_source (
  source_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  seed_url VARCHAR2(1000) NOT NULL,
  domain VARCHAR2(255) NOT NULL,
  max_depth NUMBER(2) DEFAULT 3,
  active CHAR(1) DEFAULT 'Y'
);

CREATE TABLE crawl_job (
  job_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  source_id NUMBER REFERENCES crawl_source,
  status VARCHAR2(20),
  pages_fetched NUMBER DEFAULT 0,
  started_at TIMESTAMP,
  finished_at TIMESTAMP
);

CREATE TABLE page (
  page_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  url VARCHAR2(2000) NOT NULL,
  url_hash CHAR(64) UNIQUE NOT NULL,
  content_hash CHAR(64),
  canonical_url VARCHAR2(2000),
  title VARCHAR2(500),
  content CLOB,
  lang VARCHAR2(10),
  doc_length NUMBER,
  pagerank NUMBER(12,10) DEFAULT 0,
  http_status NUMBER(3),
  is_deleted CHAR(1) DEFAULT 'N',
  fetched_at TIMESTAMP,
  source_id NUMBER REFERENCES crawl_source
);

CREATE TABLE page_link (
  from_page_id NUMBER REFERENCES page,
  to_page_id NUMBER REFERENCES page,
  PRIMARY KEY (from_page_id, to_page_id)
);

CREATE TABLE term (
  term_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  term VARCHAR2(100) UNIQUE NOT NULL,
  doc_freq NUMBER DEFAULT 0
);

CREATE TABLE posting (
  term_id NUMBER REFERENCES term,
  page_id NUMBER REFERENCES page,
  term_freq NUMBER NOT NULL,
  in_title CHAR(1) DEFAULT 'N',
  PRIMARY KEY (term_id, page_id)
) ORGANIZATION INDEX;

CREATE TABLE posting_position (
  term_id NUMBER NOT NULL,
  page_id NUMBER NOT NULL,
  pos NUMBER NOT NULL,
  PRIMARY KEY (term_id, page_id, pos)
) ORGANIZATION INDEX COMPRESS 2;

CREATE TABLE index_stats (
  stat_id NUMBER PRIMARY KEY,
  total_docs NUMBER,
  avg_doc_length NUMBER(10,2),
  updated_at TIMESTAMP
);

CREATE TABLE crawl_queue (
  queue_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  job_id NUMBER REFERENCES crawl_job,
  url VARCHAR2(2000) NOT NULL,
  url_hash CHAR(64) NOT NULL,
  depth NUMBER(2),
  status VARCHAR2(12) DEFAULT 'PENDING',
  retry_count NUMBER(2) DEFAULT 0,
  CONSTRAINT uq_queue UNIQUE (job_id, url_hash)
);

CREATE TABLE search_log (
  log_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id NUMBER REFERENCES app_user,
  query_text VARCHAR2(500),
  result_count NUMBER,
  latency_ms NUMBER,
  searched_at TIMESTAMP DEFAULT SYSTIMESTAMP
);

CREATE TABLE click_log (
  click_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  log_id NUMBER REFERENCES search_log,
  page_id NUMBER REFERENCES page,
  rank_position NUMBER
);

CREATE TABLE bookmark (
  user_id NUMBER REFERENCES app_user,
  page_id NUMBER REFERENCES page,
  PRIMARY KEY (user_id, page_id)
);

CREATE TABLE judged_query (
  query_id NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  query_text VARCHAR2(500)
);

CREATE TABLE relevance_judgment (
  query_id NUMBER REFERENCES judged_query,
  page_id NUMBER REFERENCES page,
  grade NUMBER(1),
  PRIMARY KEY (query_id, page_id)
);

CREATE INDEX idx_page_source ON page(source_id);
CREATE INDEX idx_log_query ON search_log(query_text);

INSERT INTO index_stats (stat_id, total_docs, avg_doc_length, updated_at) VALUES (1, 0, 0, SYSTIMESTAMP);
