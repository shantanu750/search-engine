package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "index_stats")
@Getter @Setter @NoArgsConstructor
public class IndexStats {
    @Id @Column(name = "stat_id") private Long id;
    @Column(name = "total_docs") private Long totalDocs;
    @Column(name = "avg_doc_length") private Double avgDocLength;
    @Column(name = "updated_at") private LocalDateTime updatedAt;
}
