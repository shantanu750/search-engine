package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "relevance_judgment")
@Getter @Setter @NoArgsConstructor
public class RelevanceJudgment {
    @EmbeddedId private Id id;
    private Integer grade;

    @Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "query_id") private Long queryId;
        @Column(name = "page_id") private Long pageId;
    }
}
