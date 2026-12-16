package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "crawl_source") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class CrawlSource {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "source_id") private Long id;
    @Column(name = "seed_url") private String seedUrl;
    private String domain;
    @Column(name = "max_depth") private Integer maxDepth;
    private String active;
}
