ALTER TABLE page ADD (domain VARCHAR2(255));

UPDATE page
   SET domain = LOWER(REGEXP_SUBSTR(url, '^https?://([^/:?#]+)', 1, 1, NULL, 1))
 WHERE domain IS NULL;

CREATE INDEX idx_page_domain ON page(domain, is_deleted, page_id);
CREATE INDEX idx_page_score_cover ON page(page_id, is_deleted, doc_length, pagerank, domain, lang);
CREATE INDEX idx_posting_term_tf ON posting(term_id, in_title, term_freq DESC, page_id);
