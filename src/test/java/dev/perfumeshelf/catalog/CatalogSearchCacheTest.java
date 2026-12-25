package dev.perfumeshelf.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogSearchCacheTest {
    @Test void unavailableRedisDoesNotBreakCatalogSearch() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("offline"));
        var cache = new CatalogSearchCache(redis, new ObjectMapper(), Duration.ofSeconds(60), "test:");
        var expected = List.of(new Catalog.Perfume("demo", "Demo", "Example", "Fictional", List.of("cedar")));
        assertEquals(expected, cache.search("cedar", "example", () -> expected));
        assertNotEquals(cache.key("a", "bc"), cache.key("ab", "c"));
    }
}
