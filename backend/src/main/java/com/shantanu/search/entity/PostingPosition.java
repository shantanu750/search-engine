package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "posting_position")
@Getter @Setter @NoArgsConstructor
public class PostingPosition {
    @EmbeddedId private Id id;

    @Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "term_id") private Long termId;
        @Column(name = "page_id") private Long pageId;
        @Column(name = "pos") private Long pos;
    }
}
