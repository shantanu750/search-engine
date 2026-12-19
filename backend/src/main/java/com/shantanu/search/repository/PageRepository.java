package com.shantanu.search.repository;

import com.shantanu.search.entity.Page;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PageRepository extends JpaRepository<Page, Long> {
    Optional<Page> findByUrlHash(String urlHash);
}
