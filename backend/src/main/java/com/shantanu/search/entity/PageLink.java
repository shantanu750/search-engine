package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "page_link")
@Getter @Setter @NoArgsConstructor
public class PageLink {
    @EmbeddedId private Id id;

    @Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "from_page_id") private Long fromPageId;
        @Column(name = "to_page_id") private Long toPageId;
    }
}
