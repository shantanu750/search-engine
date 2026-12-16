package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "page") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class Page {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "page_id") private Long id;
    private String url;
    @Column(name = "url_hash") private String urlHash;
    @Column(name = "content_hash") private String contentHash;
    @Column(name = "canonical_url") private String canonicalUrl;
    private String title;
    @Lob private String content;
    private String lang;
    @Column(name = "doc_length") private Long docLength;
    private Double pagerank;
    @Column(name = "http_status") private Integer httpStatus;
    @Column(name = "is_deleted") private String isDeleted;
    @Column(name = "fetched_at") private LocalDateTime fetchedAt;
    @Column(name = "source_id") private Long sourceId;
}
