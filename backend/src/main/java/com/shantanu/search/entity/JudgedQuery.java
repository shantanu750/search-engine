package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "judged_query")
@Getter @Setter @NoArgsConstructor
public class JudgedQuery {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "query_id") private Long id;
    @Column(name = "query_text") private String queryText;
}
