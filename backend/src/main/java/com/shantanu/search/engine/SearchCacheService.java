package com.shantanu.search.engine;

import com.shantanu.search.crawler.Hashing;
import com.shantanu.search.dto.SearchResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** Cache-aside Redis layer for search results with 5-minute TTL and fail-open fallback. */
@Service
public class SearchCacheService {

    private static final Logger log = LoggerFactory.getLogger(SearchCacheService.class);
    private static final String PREFIX = "search:v1:";
    private static final Duration TTL = Duration.ofMinutes(5);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;

    public SearchCacheService(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
    }

    public String keyFor(String query, int page, int size, String domain, String lang) {
        String raw = String.join("|",
                query == null ? "" : query.trim().toLowerCase(),
                String.valueOf(page),
                String.valueOf(size),
                domain == null ? "" : domain.trim().toLowerCase(),
                lang == null ? "" : lang.trim().toLowerCase());
        return PREFIX + Hashing.sha256Hex(raw);
    }

    public Optional<SearchResponse> get(String key) {
        try {
            String json = redis.opsForValue().get(key);
            if (json == null) return Optional.empty();
            return Optional.of(mapper.readValue(json, SearchResponse.class));
        } catch (Exception e) {
            log.debug("Redis cache get skipped: {}", e.getMessage());
            return Optional.empty();
        }
    }

    public void put(String key, SearchResponse response) {
        try {
            String json = mapper.writeValueAsString(response);
            redis.opsForValue().set(key, json, TTL);
        } catch (Exception e) {
            log.debug("Redis cache put skipped: {}", e.getMessage());
        }
    }

    public void evictAll() {
        try {
            Set<String> keys = redis.keys(PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (Exception e) {
            log.debug("Redis cache evict skipped: {}", e.getMessage());
        }
    }
}
