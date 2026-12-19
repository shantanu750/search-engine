package com.shantanu.search.repository;

import com.shantanu.search.entity.RelevanceJudgment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RelevanceJudgmentRepository extends JpaRepository<RelevanceJudgment, RelevanceJudgment.Id> {
    List<RelevanceJudgment> findByIdQueryId(Long queryId);
}
