package dev.perfumeshelf.catalog;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("redis-catalog")
@EnabledIfEnvironmentVariable(named = "CATALOG_TEST_REDIS_PORT", matches = "[0-9]+")
@EnabledIfEnvironmentVariable(named = "OUTBOX_TEST_DATABASE_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:.*")
class CatalogCacheIntegrationTest {
    private static final String PREFIX = "perfume:test:" + UUID.randomUUID() + ":";
    @Autowired Catalog catalog;
    @Autowired CatalogSearchCache cache;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcClient jdbc;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("OUTBOX_TEST_DATABASE_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("DATABASE_USER", "perfume"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only"));
        properties.add("spring.data.redis.port", () -> System.getenv("CATALOG_TEST_REDIS_PORT"));
        properties.add("perfume.catalog.cache-prefix", () -> PREFIX);
    }

    @Test void cachesNormalizedPublicQueriesWithoutMixingFilters() {
        var id = UUID.randomUUID().toString();
        var note = "test-note-" + id;
        var brand = "Example";
        String key = cache.key(note, "example");
        String other = cache.key(note, "other");
        try {
            jdbc.sql("insert into perfume(id,name,brand,description) values (:id,'Test',:brand,'Demo')")
                .param("id", id).param("brand", brand).update();
            jdbc.sql("insert into perfume_note(perfume_id,note) values (:id,:note)")
                .param("id", id).param("note", note).update();
            var first = catalog.search(note, brand);
            assertEquals(1, first.size());
            assertEquals(id, first.getFirst().id());
            assertTrue(redis.getExpire(key, TimeUnit.SECONDS) > 0);
            jdbc.sql("delete from perfume where id=:id").param("id", id).update();
            assertEquals(first, catalog.search(" " + note.toUpperCase(java.util.Locale.ROOT) + " ", " EXAMPLE "));
            assertTrue(catalog.search(note, "other").isEmpty());
            assertNotEquals(key, other);
            redis.delete(key);
            assertTrue(catalog.search(note, brand).isEmpty());
            redis.opsForValue().set(key, "invalid-json");
            assertTrue(catalog.search(note, brand).isEmpty());
        } finally {
            redis.delete(java.util.List.of(key, other));
            jdbc.sql("delete from perfume where id=:id").param("id", id).update();
        }
    }
}
