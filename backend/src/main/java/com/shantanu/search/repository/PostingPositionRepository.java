package com.shantanu.search.repository;

import com.shantanu.search.entity.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostingPositionRepository extends JpaRepository<PostingPosition, PostingPosition.Id> {}
