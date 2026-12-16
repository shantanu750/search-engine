package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "posting") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class Posting {
    @EmbeddedId private Id id;
    @Column(name = "term_freq") private Long termFreq;
    @Column(name = "in_title") private String inTitle;

    @Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "term_id") private Long termId;
        @Column(name = "page_id") private Long pageId;
    }
}
