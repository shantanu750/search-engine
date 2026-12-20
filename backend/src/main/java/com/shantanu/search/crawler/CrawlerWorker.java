package com.shantanu.search.crawler;

import com.shantanu.search.entity.CrawlJob;
import com.shantanu.search.entity.CrawlQueue;
import com.shantanu.search.entity.CrawlSource;
import com.shantanu.search.entity.Page;
import com.shantanu.search.entity.PageLink;
import com.shantanu.search.repository.CrawlJobRepository;
import com.shantanu.search.repository.CrawlSourceRepository;
import com.shantanu.search.repository.PageLinkRepository;
import com.shantanu.search.repository.PageRepository;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Multi-threaded crawler backed by Oracle UrlFrontier, RobotsTxtChecker, and DomainThrottle. */
@Service
public class CrawlerWorker {

    private static final Logger log = LoggerFactory.getLogger(CrawlerWorker.class);
    private static final int EMPTY_POLL_LIMIT = 5;
    private static final long EMPTY_POLL_SLEEP_MS = 100;

    private final UrlFrontier frontier;
    private final RobotsTxtChecker robots;
    private final DomainThrottle throttle;
    private final PageFetcher fetcher;
    private final CrawlSourceRepository sourceRepo;
    private final CrawlJobRepository jobRepo;
    private final PageRepository pageRepo;
    private final PageLinkRepository linkRepo;

    private final Map<Long, ActiveJob> activeJobs = new ConcurrentHashMap<>();
    private volatile long defaultDelayMs = 200;

    private record ActiveJob(ExecutorService pool, AtomicBoolean stopRequested) {}

    public CrawlerWorker(
            UrlFrontier frontier,
            RobotsTxtChecker robots,
            DomainThrottle throttle,
            PageFetcher fetcher,
            CrawlSourceRepository sourceRepo,
            CrawlJobRepository jobRepo,
            PageRepository pageRepo,
            PageLinkRepository linkRepo) {
        this.frontier = frontier;
        this.robots = robots;
        this.throttle = throttle;
        this.fetcher = fetcher;
        this.sourceRepo = sourceRepo;
        this.jobRepo = jobRepo;
        this.pageRepo = pageRepo;
        this.linkRepo = linkRepo;
    }

    /** Package-private hook so tests can disable politeness sleep. */
    void setDefaultDelayMs(long delayMs) {
        this.defaultDelayMs = delayMs;
    }

    public CrawlJob startJob(long sourceId, int maxPages, int threads) {
        CrawlSource source = sourceRepo.findById(sourceId)
                .orElseThrow(() -> new IllegalArgumentException("CrawlSource not found: " + sourceId));

        CrawlJob job = new CrawlJob();
        job.setSourceId(source.getId());
        job.setStatus("RUNNING");
        job.setPagesFetched(0L);
        job.setStartedAt(LocalDateTime.now());
        job = jobRepo.save(job);

        frontier.offer(job.getId(), source.getSeedUrl(), 0);
        launchWorkers(job, source, maxPages, Math.max(1, threads));
        return job;
    }

    public CrawlJob resumeJob(long jobId, int maxPages, int threads) {
        if (activeJobs.containsKey(jobId)) {
            return jobRepo.findById(jobId).orElseThrow();
        }
        CrawlJob job = jobRepo.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("CrawlJob not found: " + jobId));
        long sourceId = job.getSourceId();
        CrawlSource source = sourceRepo.findById(sourceId)
                .orElseThrow(() -> new IllegalArgumentException("CrawlSource not found: " + sourceId));

        frontier.recoverStuck(jobId);
        job.setStatus("RUNNING");
        job.setFinishedAt(null);
        job = jobRepo.save(job);

        launchWorkers(job, source, maxPages, Math.max(1, threads));
        return job;
    }

    public CrawlJob stopJob(long jobId) {
        ActiveJob active = activeJobs.remove(jobId);
        if (active != null) {
            active.stopRequested().set(true);
            active.pool().shutdownNow();
        }
        CrawlJob job = jobRepo.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("CrawlJob not found: " + jobId));
        if ("RUNNING".equals(job.getStatus())) {
            job.setStatus("STOPPED");
            job.setFinishedAt(LocalDateTime.now());
            job = jobRepo.save(job);
        }
        return job;
    }

    public boolean isRunning(long jobId) {
        return activeJobs.containsKey(jobId);
    }

    private void launchWorkers(CrawlJob job, CrawlSource source, int maxPages, int threads) {
        long jobId = job.getId();
        AtomicBoolean stopRequested = new AtomicBoolean(false);
        AtomicInteger remainingWorkers = new AtomicInteger(threads);
        AtomicLong fetchedCounter = new AtomicLong(job.getPagesFetched() == null ? 0L : job.getPagesFetched());

        ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
            Thread t = new Thread(r, "crawler-job-" + jobId);
            t.setDaemon(true);
            return t;
        });

        activeJobs.put(jobId, new ActiveJob(pool, stopRequested));

        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                try {
                    runWorkerLoop(jobId, source, maxPages, stopRequested, fetchedCounter);
                } finally {
                    if (remainingWorkers.decrementAndGet() == 0) {
                        finishJob(jobId, stopRequested.get(), fetchedCounter.get(), pool);
                    }
                }
            });
        }
    }

    private void runWorkerLoop(
            long jobId,
            CrawlSource source,
            int maxPages,
            AtomicBoolean stopRequested,
            AtomicLong fetchedCounter) {

        int emptyPolls = 0;
        int maxDepth = source.getMaxDepth() == null ? 3 : source.getMaxDepth();

        while (!stopRequested.get() && !Thread.currentThread().isInterrupted()) {
            if (fetchedCounter.get() >= maxPages) {
                break;
            }

            Optional<CrawlQueue> next = frontier.claimNext(jobId);
            if (next.isEmpty()) {
                emptyPolls++;
                if (emptyPolls >= EMPTY_POLL_LIMIT) break;
                try {
                    Thread.sleep(EMPTY_POLL_SLEEP_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                continue;
            }
            emptyPolls = 0;

            CrawlQueue item = next.get();
            processItem(jobId, source, maxDepth, maxPages, item, fetchedCounter);
        }
    }

    private void processItem(
            long jobId,
            CrawlSource source,
            int maxDepth,
            int maxPages,
            CrawlQueue item,
            AtomicLong fetchedCounter) {
        String url = item.getUrl();
        try {
            if (!robots.isAllowed(url)) {
                frontier.markDone(item.getId());
                return;
            }

            String host = URI.create(url).getHost();
            long delay = Math.max(defaultDelayMs, robots.crawlDelayMs(url));
            if (host != null && delay > 0) {
                throttle.awaitTurn(host, delay);
            }

            PageFetcher.FetchResult res = fetcher.fetch(url);
            if (res.statusCode() == 200 && res.text() != null && !res.text().isBlank()) {
                long count = fetchedCounter.incrementAndGet();
                if (count > maxPages) {
                    fetchedCounter.decrementAndGet();
                    frontier.recoverStuck(jobId);
                    return;
                }

                Page saved = upsertPage(source.getId(), item, res);
                updateJobProgress(jobId, count);

                int nextDepth = (item.getDepth() == null ? 0 : item.getDepth()) + 1;
                for (String rawLink : res.links()) {
                    Optional<String> norm = UrlNormalizer.normalize(url, rawLink);
                    if (norm.isEmpty()) continue;
                    String targetUrl = norm.get();
                    if (!matchesDomain(targetUrl, source.getDomain())) continue;
                    if (!matchesPathPrefix(targetUrl, source.getPathPrefix())) continue;

                    if (nextDepth <= maxDepth) {
                        frontier.offer(jobId, targetUrl, nextDepth);
                    }
                    recordLinkIfTargetExists(saved.getId(), targetUrl);
                }
            }
            frontier.markDone(item.getId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // Leave row IN_PROGRESS so recoverStuck() picks it up on resume
        } catch (Exception e) {
            log.warn("Crawl failed for {} (queueId={}): {}", url, item.getId(), e.getMessage());
            frontier.markFailed(item.getId());
        }
    }

    private Page upsertPage(long sourceId, CrawlQueue item, PageFetcher.FetchResult res) {
        String urlHash = item.getUrlHash();
        Page page = pageRepo.findByUrlHash(urlHash).orElseGet(Page::new);
        page.setUrl(item.getUrl());
        page.setUrlHash(urlHash);
        page.setContentHash(Hashing.sha256Hex(res.text()));
        page.setCanonicalUrl(res.canonicalUrl());
        page.setTitle(res.title());
        page.setContent(res.text());
        page.setLang(res.lang());
        page.setDocLength((long) res.text().trim().split("\\s+").length);
        page.setHttpStatus(res.statusCode());
        page.setIsDeleted("N");
        page.setFetchedAt(LocalDateTime.now());
        page.setSourceId(sourceId);
        return pageRepo.save(page);
    }

    private void recordLinkIfTargetExists(Long fromPageId, String targetUrl) {
        if (fromPageId == null) return;
        String targetHash = Hashing.sha256Hex(targetUrl);
        pageRepo.findByUrlHash(targetHash).ifPresent(target -> {
            if (target.getId().equals(fromPageId)) return;
            PageLink.Id linkId = new PageLink.Id(fromPageId, target.getId());
            if (!linkRepo.existsById(linkId)) {
                try {
                    PageLink link = new PageLink();
                    link.setId(linkId);
                    linkRepo.save(link);
                } catch (DataIntegrityViolationException ignored) {
                    // Concurrent worker inserted the same edge
                }
            }
        });
    }

    static boolean matchesPathPrefix(String url, String pathPrefix) {
        if (pathPrefix == null || pathPrefix.isBlank()) return true;
        try {
            String path = URI.create(url).getPath();
            if (path == null || path.isEmpty()) path = "/";
            String normPrefix = pathPrefix.trim();
            if (!normPrefix.startsWith("/")) normPrefix = "/" + normPrefix;
            if (normPrefix.endsWith("/")) {
                return path.startsWith(normPrefix);
            }
            return path.equals(normPrefix) || path.startsWith(normPrefix + "/");
        } catch (Exception e) {
            return false;
        }
    }

    private boolean matchesDomain(String url, String allowedDomain) {
        if (allowedDomain == null || allowedDomain.isBlank()) return true;
        try {
            String host = URI.create(url).getHost();
            return host != null && (host.equalsIgnoreCase(allowedDomain)
                    || host.toLowerCase().endsWith("." + allowedDomain.toLowerCase()));
        } catch (Exception e) {
            return false;
        }
    }

    private void updateJobProgress(long jobId, long count) {
        jobRepo.findById(jobId).ifPresent(j -> {
            j.setPagesFetched(count);
            jobRepo.save(j);
        });
    }

    private void finishJob(long jobId, boolean wasStopped, long finalCount, ExecutorService pool) {
        activeJobs.remove(jobId);
        pool.shutdown();
        jobRepo.findById(jobId).ifPresent(j -> {
            j.setPagesFetched(finalCount);
            if (!wasStopped && "RUNNING".equals(j.getStatus())) {
                j.setStatus("COMPLETED");
                j.setFinishedAt(LocalDateTime.now());
            }
            jobRepo.save(j);
        });
    }
}
