package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "crawl_job") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class CrawlJob {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "job_id") private Long id;
    @Column(name = "source_id") private Long sourceId;
    private String status;
    @Column(name = "pages_fetched") private Long pagesFetched;
    @Column(name = "started_at") private LocalDateTime startedAt;
    @Column(name = "finished_at") private LocalDateTime finishedAt;
}
