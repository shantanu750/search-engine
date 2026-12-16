package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "term") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class Term {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "term_id") private Long id;
    @Column(name = "term") private String term;
    @Column(name = "doc_freq") private Long docFreq;
}
