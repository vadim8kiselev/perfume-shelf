package dev.perfumeshelf.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("redis-catalog")
class CatalogSearchCache {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(CatalogSearchCache.class);
    private static final TypeReference<List<Catalog.Perfume>> RESULTS = new TypeReference<>() {};
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Duration ttl;
    private final String prefix;

    CatalogSearchCache(StringRedisTemplate redis, ObjectMapper json,
                       @Value("${perfume.catalog.cache-ttl:60s}") Duration ttl,
                       @Value("${perfume.catalog.cache-prefix:perfume:catalog:v1:}") String prefix) {
        if (ttl.isNegative() || ttl.isZero()) throw new IllegalArgumentException("Cache TTL must be positive");
        this.redis = redis;
        this.json = json;
        this.ttl = ttl;
        this.prefix = prefix;
    }

    List<Catalog.Perfume> search(String note, String brand, Supplier<List<Catalog.Perfume>> load) {
        String key = key(note, brand);
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                var result = json.readValue(cached, RESULTS);
                if (result != null) return result;
            }
        } catch (DataAccessException | JsonProcessingException e) {
            LOG.debug("Catalog cache read failed; querying PostgreSQL");
        }

        var result = load.get();
        try {
            redis.opsForValue().set(key, json.writeValueAsString(result), ttl);
        } catch (DataAccessException | JsonProcessingException e) {
            LOG.debug("Catalog cache write failed; returning PostgreSQL result");
        }
        return result;
    }

    String key(String note, String brand) {
        try {
            // Length-prefix the first field so any valid pair has unambiguous encoding.
            var bytes = (note.length() + ":" + note + brand).getBytes(StandardCharsets.UTF_8);
            return prefix + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
