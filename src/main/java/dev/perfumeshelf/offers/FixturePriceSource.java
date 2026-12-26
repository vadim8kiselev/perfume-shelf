package dev.perfumeshelf.offers;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

final class FixturePriceSource implements PriceObservationSource {
    private static final int MAX_BYTES = 1024 * 1024;
    private final Path path;
    private final ObjectMapper json;

    FixturePriceSource(Path path, ObjectMapper json) {
        this.path = path;
        this.json = json;
    }

    @Override
    public List<Observation> load() throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(path)) {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("Fixture exceeds 1 MiB");
        var document = json.readerFor(JsonNode.class)
            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .<JsonNode>readValue(bytes);
        if (!document.isObject() || document.size() != 3 || !document.path("version").isIntegralNumber()
            || !document.path("version").canConvertToInt() || document.path("version").intValue() != 1 || !"synthetic".equals(document.path("source").asText()))
            throw new IllegalArgumentException("Expected version 1 synthetic price fixture");
        var observations = document.path("observations");
        if (!observations.isArray() || observations.isEmpty() || observations.size() > 1000)
            throw new IllegalArgumentException("Expected 1 to 1000 observations");
        var result = new ArrayList<Observation>();
        for (var row : observations) {
            if (!row.isObject() || row.size() != 6 || !"USD".equals(row.path("currency").asText()))
                throw new IllegalArgumentException("Expected a USD price observation");
            var timestamp = OffsetDateTime.parse(requiredText(row, "observedAt", 64)).withOffsetSameInstant(ZoneOffset.UTC);
            if (timestamp.getNano() % 1000 != 0)
                throw new IllegalArgumentException("Observation precision must not exceed microseconds");
            int cost = cents(row, "costCents");
            int market = cents(row, "marketCents");
            if (market < cost) throw new IllegalArgumentException("Market must cover cost");
            result.add(new Observation(requiredText(row, "perfumeId", 80), requiredText(row, "seller", 120),
                timestamp, cost, market));
        }
        return List.copyOf(result);
    }

    private static String requiredText(JsonNode row, String field, int maxLength) {
        var value = row.path(field);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().strip().length() > maxLength)
            throw new IllegalArgumentException("Invalid " + field);
        return value.asText().strip();
    }

    private static int cents(JsonNode row, String field) {
        var value = row.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 1 || value.intValue() > 10_000_000)
            throw new IllegalArgumentException("Invalid " + field);
        return value.intValue();
    }
}
