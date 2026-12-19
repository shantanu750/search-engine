package com.shantanu.search.repository;

import com.shantanu.search.entity.JudgedQuery;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JudgedQueryRepository extends JpaRepository<JudgedQuery, Long> {
    Optional<JudgedQuery> findByQueryText(String queryText);
}
