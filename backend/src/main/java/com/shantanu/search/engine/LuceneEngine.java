package com.shantanu.search.engine;

import com.shantanu.search.dto.ResultItem;
import com.shantanu.search.dto.SearchResponse;
import com.shantanu.search.entity.Page;
import com.shantanu.search.repository.PageRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.apache.lucene.analysis.en.EnglishAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.document.Field;
import org.apache.lucene.document.StoredField;
import org.apache.lucene.document.StringField;
import org.apache.lucene.document.TextField;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexWriter;
import org.apache.lucene.index.IndexWriterConfig;
import org.apache.lucene.index.Term;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.QueryParserBase;
import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.search.TermQuery;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.store.ByteBuffersDirectory;
import org.apache.lucene.store.Directory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** Apache Lucene BM25 baseline behind SearchEngine for side-by-side benchmarking. */
@Service("luceneEngine")
public class LuceneEngine implements SearchEngine {

    public record RebuildResult(int docsIndexed, long durationMs) {}

    private final PageRepository pageRepo;
    private final SnippetGenerator snippetGenerator;
    private final EnglishAnalyzer analyzer = new EnglishAnalyzer();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    private volatile Directory directory = new ByteBuffersDirectory();
    private volatile boolean initialized = false;

    public LuceneEngine(PageRepository pageRepo, SnippetGenerator snippetGenerator) {
        this.pageRepo = pageRepo;
        this.snippetGenerator = snippetGenerator;
    }

    /** Rebuilds the in-memory Lucene index from all non-deleted Oracle pages. */
    public RebuildResult rebuildIndex() {
        long start = System.currentTimeMillis();
        Directory fresh = new ByteBuffersDirectory();
        int count = 0;

        try (IndexWriter writer = new IndexWriter(fresh, new IndexWriterConfig(analyzer))) {
            int pageNum = 0;
            while (true) {
                var slice = pageRepo.findAll(PageRequest.of(pageNum++, 100));
                if (slice.isEmpty()) break;
                for (Page p : slice.getContent()) {
                    if ("Y".equalsIgnoreCase(p.getIsDeleted())) continue;
                    Document doc = new Document();
                    doc.add(new StoredField("pageId", p.getId()));
                    doc.add(new StoredField("url", p.getUrl() == null ? "" : p.getUrl()));
                    doc.add(new TextField("title", p.getTitle() == null ? "" : p.getTitle(), Field.Store.YES));
                    doc.add(new TextField("content", p.getContent() == null ? "" : p.getContent(), Field.Store.YES));
                    doc.add(new StringField("lang",
                            p.getLang() == null ? "en" : p.getLang().toLowerCase(Locale.ROOT),
                            Field.Store.NO));
                    writer.addDocument(doc);
                    count++;
                }
                if (!slice.hasNext()) break;
            }
            writer.commit();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to build Lucene index", e);
        }

        lock.writeLock().lock();
        try {
            this.directory = fresh;
            this.initialized = true;
        } finally {
            lock.writeLock().unlock();
        }

        return new RebuildResult(count, System.currentTimeMillis() - start);
    }

    @Override
    public SearchResponse search(String query, int page, int size) {
        return search(query, page, size, null, null);
    }

    @Override
    public SearchResponse search(String query, int page, int size, String domain, String lang) {
        long startNs = System.nanoTime();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));

        if (query == null || query.isBlank()) {
            return new SearchResponse("", List.of(), 0, elapsedMs(startNs));
        }
        if (!initialized) {
            rebuildIndex();
        }

        lock.readLock().lock();
        try (DirectoryReader reader = DirectoryReader.open(directory)) {
            if (reader.numDocs() == 0) {
                return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
            }

            IndexSearcher searcher = new IndexSearcher(reader);
            MultiFieldQueryParser parser = new MultiFieldQueryParser(
                    new String[]{"title", "content"},
                    analyzer,
                    Map.of("title", 2.0f, "content", 1.0f));
            Query textQuery = parser.parse(QueryParserBase.escape(query.trim()));

            BooleanQuery.Builder bq = new BooleanQuery.Builder();
            bq.add(textQuery, BooleanClause.Occur.MUST);
            if (lang != null && !lang.isBlank()) {
                bq.add(new TermQuery(new Term("lang", lang.trim().toLowerCase(Locale.ROOT))),
                        BooleanClause.Occur.FILTER);
            }

            int limit = (safePage + 1) * safeSize;
            TopDocs topDocs = searcher.search(bq.build(), Math.max(limit, 10));
            ScoreDoc[] hits = topDocs.scoreDocs;

            List<String> snippetTerms = new ArrayList<>();
            for (String raw : query.trim().split("\\s+")) {
                if (raw.length() >= 2) snippetTerms.add(raw);
            }

            int from = safePage * safeSize;
            List<ResultItem> items = new ArrayList<>();
            for (int i = from; i < Math.min(hits.length, from + safeSize); i++) {
                Document doc = searcher.storedFields().document(hits[i].doc);
                String url = doc.get("url");
                if (domain != null && !domain.isBlank()
                        && !url.toLowerCase(Locale.ROOT).contains("://" + domain.trim().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                long pageId = doc.getField("pageId").numericValue().longValue();
                String title = doc.get("title");
                String content = doc.get("content");
                String snippet = snippetGenerator.generate(content, snippetTerms);
                double score = Math.round(hits[i].score * 10_000.0) / 10_000.0;
                items.add(new ResultItem(pageId, url, title, snippet, score));
            }

            return new SearchResponse(query, items, topDocs.totalHits.value, elapsedMs(startNs));
        } catch (Exception e) {
            return new SearchResponse(query, List.of(), 0, elapsedMs(startNs));
        } finally {
            lock.readLock().unlock();
        }
    }

    private static long elapsedMs(long startNs) {
        return (System.nanoTime() - startNs) / 1_000_000L;
    }
}
