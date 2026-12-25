package dev.perfumeshelf.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("elasticsearch-catalog")
class ElasticsearchCatalog implements ApplicationRunner {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(ElasticsearchCatalog.class);
    private final Catalog catalog;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final String baseUrl;
    private final String prefix;
    private volatile String index;

    ElasticsearchCatalog(Catalog catalog, ObjectMapper json,
                         @Value("${perfume.catalog.elasticsearch-url:http://127.0.0.1:9200}") String baseUrl,
                         @Value("${perfume.catalog.elasticsearch-prefix:perfume-catalog-v1}") String prefix) {
        if (!prefix.matches("[a-z][a-z0-9-]{0,80}")) throw new IllegalArgumentException("Invalid search index prefix");
        this.catalog = catalog;
        this.json = json;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.prefix = prefix;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        // An immutable demo snapshot keeps pagination stable and makes restarts idempotent.
        var rows = catalog.query("", "");
        var digest = MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(rows));
        String candidate = prefix + "-" + HexFormat.of().formatHex(digest);
        var exists = request("HEAD", "/" + candidate, null, null);
        if (exists.statusCode() == 404) {
            var created = request("PUT", "/" + candidate, """
                {"settings":{"number_of_shards":1,"number_of_replicas":0},
                 "mappings":{"dynamic":"strict","properties":{
                   "id":{"type":"keyword"},"name":{"type":"keyword"},
                   "brand":{"type":"keyword"},"brandKey":{"type":"keyword"},
                   "description":{"type":"text"},"notes":{"type":"keyword"}}}}
                """, "application/json");
            // An identical snapshot can be created concurrently by another demo instance.
            if (created.statusCode() >= 300 &&
                !created.body().contains("resource_already_exists_exception")) requireSuccess(created);
        } else requireSuccess(exists);

        // Always replay the snapshot, so an interrupted previous startup is safe to retry.
        for (int start = 0; start < rows.size(); start += 200) {
            var batch = new StringBuilder();
            for (var row : rows.subList(start, Math.min(start + 200, rows.size()))) {
                var action = json.createObjectNode();
                action.putObject("index").put("_id", row.id());
                batch.append(json.writeValueAsString(action)).append('\n');
                var document = json.valueToTree(row);
                ((com.fasterxml.jackson.databind.node.ObjectNode) document)
                    .put("brandKey", row.brand().toLowerCase(Locale.ROOT));
                batch.append(json.writeValueAsString(document)).append('\n');
            }
            var result = requireSuccess(request("POST", "/" + candidate + "/_bulk?refresh=true",
                batch.toString(), "application/x-ndjson"));
            if (json.readTree(result.body()).path("errors").asBoolean(true))
                throw new IOException("Catalog index batch failed");
        }
        index = candidate;
    }

    Optional<List<Catalog.Perfume>> search(String note, String brand) {
        String snapshot = index;
        if (snapshot == null) return Optional.empty();
        try {
            var query = json.createObjectNode();
            query.put("size", 200);
            query.putArray("_source").add("id").add("name").add("brand").add("description").add("notes");
            query.putArray("sort").add("name").add("id");
            var filters = query.putObject("query").putObject("bool").putArray("filter");
            if (!note.isEmpty()) filters.addObject().putObject("term").put("notes", note);
            if (!brand.isEmpty()) filters.addObject().putObject("term").put("brandKey", brand);
            List<Catalog.Perfume> results = new ArrayList<>();
            while (true) {
                var response = requireSuccess(request("POST", "/" + snapshot + "/_search",
                    json.writeValueAsString(query), "application/json"));
                var hits = json.readTree(response.body()).path("hits").path("hits");
                if (!hits.isArray()) throw new IOException("Invalid search response");
                for (JsonNode hit : hits)
                    results.add(json.treeToValue(hit.path("_source"), Catalog.Perfume.class));
                if (hits.size() < 200) return Optional.of(List.copyOf(results));
                var after = hits.get(hits.size() - 1).path("sort");
                if (!after.isArray() || after.equals(query.path("search_after")))
                    throw new IOException("Invalid search cursor");
                query.set("search_after", after);
            }
        } catch (IOException e) {
            LOG.debug("Elasticsearch catalog unavailable; using PostgreSQL");
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Catalog search interrupted", e);
        }
    }

    private HttpResponse<String> request(String method, String path, String body, String contentType)
            throws IOException, InterruptedException {
        var builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(5));
        if (contentType != null) builder.header("Content-Type", contentType);
        return http.send(builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> requireSuccess(HttpResponse<String> response) throws IOException {
        if (response.statusCode() >= 300) throw new IOException("Elasticsearch HTTP " + response.statusCode());
        return response;
    }
}
