package com.shantanu.search.engine;

import static org.junit.jupiter.api.Assertions.*;

import com.shantanu.search.dto.ResultItem;
import com.shantanu.search.dto.SearchResponse;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class SearchCacheServiceTest {

    @Autowired SearchCacheService cache;

    @Test
    void putsGetsAndEvictsSearchResponseInRedis() {
        String key = cache.keyFor("zyxcachetest", 0, 10, null, null);
        SearchResponse sample = new SearchResponse(
                "zyxcachetest",
                List.of(new ResultItem(1L, "https://a.com", "A", "snippet", 1.5)),
                1L,
                42L);

        cache.put(key, sample);
        Optional<SearchResponse> loaded = cache.get(key);
        assertTrue(loaded.isPresent(), "Expected cached SearchResponse from Redis");
        assertEquals("zyxcachetest", loaded.get().query());
        assertEquals(1, loaded.get().results().size());

        cache.evictAll();
        assertTrue(cache.get(key).isEmpty());
    }
}
