package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "click_log")
@Getter @Setter @NoArgsConstructor
public class ClickLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "click_id") private Long id;
    @Column(name = "log_id") private Long logId;
    @Column(name = "page_id") private Long pageId;
    @Column(name = "rank_position") private Integer rankPosition;
}
