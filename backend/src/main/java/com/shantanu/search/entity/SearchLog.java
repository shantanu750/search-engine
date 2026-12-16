package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "search_log") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class SearchLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id") private Long id;
    @Column(name = "user_id") private Long userId;
    @Column(name = "query_text") private String queryText;
    @Column(name = "result_count") private Long resultCount;
    @Column(name = "latency_ms") private Long latencyMs;
    @Column(name = "searched_at", insertable = false, updatable = false) private LocalDateTime searchedAt;
}
