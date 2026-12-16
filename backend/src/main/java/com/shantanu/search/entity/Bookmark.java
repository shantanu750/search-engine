package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "bookmark")
@Getter @Setter @NoArgsConstructor
public class Bookmark {
    @EmbeddedId private Id id;

    @Embeddable @Getter @Setter @NoArgsConstructor @AllArgsConstructor @EqualsAndHashCode
    public static class Id implements Serializable {
        @Column(name = "user_id") private Long userId;
        @Column(name = "page_id") private Long pageId;
    }
}
