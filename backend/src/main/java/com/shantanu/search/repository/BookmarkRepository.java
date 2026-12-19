package com.shantanu.search.repository;

import com.shantanu.search.entity.Bookmark;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookmarkRepository extends JpaRepository<Bookmark, Bookmark.Id> {
    List<Bookmark> findByIdUserId(Long userId);
}
