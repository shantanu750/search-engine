package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "crawl_queue") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class CrawlQueue {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "queue_id") private Long id;
    @Column(name = "job_id") private Long jobId;
    private String url;
    @Column(name = "url_hash") private String urlHash;
    private Integer depth;
    private String status;
    @Column(name = "retry_count") private Integer retryCount;
}
