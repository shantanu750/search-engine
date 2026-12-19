package com.shantanu.search.controller;

import com.shantanu.search.entity.ClickLog;
import com.shantanu.search.repository.ClickLogRepository;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/clicks")
public class ClickController {

    public record ClickRequest(Long logId, Long pageId, Integer rankPosition) {}

    private final ClickLogRepository clickRepo;

    public ClickController(ClickLogRepository clickRepo) {
        this.clickRepo = clickRepo;
    }

    @PostMapping
    public ResponseEntity<?> recordClick(@RequestBody ClickRequest req) {
        if (req.pageId() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "pageId is required"));
        }
        ClickLog log = new ClickLog();
        log.setLogId(req.logId());
        log.setPageId(req.pageId());
        log.setRankPosition(req.rankPosition() == null ? 0 : req.rankPosition());
        ClickLog saved = clickRepo.save(log);
        return ResponseEntity.ok(Map.of("clickId", saved.getId()));
    }
}
