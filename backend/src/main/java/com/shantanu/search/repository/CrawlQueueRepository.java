package com.shantanu.search.repository;

import com.shantanu.search.entity.CrawlQueue;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface CrawlQueueRepository extends JpaRepository<CrawlQueue, Long> {

    boolean existsByJobIdAndUrlHash(Long jobId, String urlHash);

    /** Best candidate: shallowest depth first, then oldest. */
    Optional<CrawlQueue> findFirstByJobIdAndStatusOrderByDepthAscIdAsc(Long jobId, String status);

    @Transactional
    void deleteByJobId(Long jobId);

    /** Compare-and-set: returns 1 only for the single thread that wins the row. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CrawlQueue q SET q.status = 'IN_PROGRESS' WHERE q.id = :id AND q.status = 'PENDING'")
    int claim(@Param("id") long id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CrawlQueue q SET q.status = 'DONE' WHERE q.id = :id")
    int markDone(@Param("id") long id);

    /** retry_count + 1; back to PENDING while under 3 attempts, otherwise FAILED. */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CrawlQueue q SET q.retryCount = COALESCE(q.retryCount, 0) + 1, "
            + "q.status = CASE WHEN COALESCE(q.retryCount, 0) + 1 < 3 THEN 'PENDING' ELSE 'FAILED' END "
            + "WHERE q.id = :id")
    int markFailed(@Param("id") long id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CrawlQueue q SET q.status = 'PENDING' WHERE q.jobId = :jobId AND q.status = 'IN_PROGRESS'")
    int recoverStuck(@Param("jobId") long jobId);
}
