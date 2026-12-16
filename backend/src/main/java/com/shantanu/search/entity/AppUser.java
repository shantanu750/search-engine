package com.shantanu.search.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.DynamicInsert;
import java.io.Serializable;
import java.time.LocalDateTime;

@Entity @Table(name = "app_user") @DynamicInsert
@Getter @Setter @NoArgsConstructor
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id") private Long id;
    private String email;
    @Column(name = "password_hash") private String passwordHash;
    private String role;
    @Column(name = "created_at", insertable = false, updatable = false) private LocalDateTime createdAt;
}
