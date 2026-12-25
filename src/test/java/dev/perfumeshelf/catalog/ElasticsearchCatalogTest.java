package dev.perfumeshelf.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ElasticsearchCatalogTest {
    @Test void replaysSnapshotPaginatesSearchAndReportsUnavailableIndex() throws Exception {
        var json = new ObjectMapper();
        var rows = IntStream.range(0, 201).mapToObj(i -> new Catalog.Perfume("id-" + i,
            "Name %03d".formatted(i), "Example", "Demo", List.of("cedar"))).toList();
        var catalog = new Catalog(null, null, null) {
            @Override List<Perfume> query(String note, String brand) { return rows; }
        };
        var created = new AtomicBoolean();
        var failed = new AtomicBoolean();
        var batches = new AtomicInteger();
        var searches = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                int code = 200;
                String response = "{}";
                if (method.equals("HEAD")) {
                    exchange.sendResponseHeaders(created.get() ? 200 : 404, -1);
                    return;
                } else if (method.equals("PUT")) {
                    created.set(true);
                    var mapping = json.readTree(exchange.getRequestBody());
                    assertEquals("keyword", mapping.at("/mappings/properties/notes/type").asText());
                } else if (path.endsWith("/_bulk")) {
                    var lines = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
                    int batch = batches.getAndIncrement();
                    assertEquals(batch % 2 == 0 ? 400 : 2, lines.size());
                    assertEquals("example", json.readTree(lines.get(1)).path("brandKey").asText());
                    response = "{\"errors\":false}";
                } else if (path.endsWith("/_search")) {
                    if (failed.get()) code = 503;
                    else {
                        var query = json.readTree(exchange.getRequestBody());
                        assertEquals("cedar", query.at("/query/bool/filter/0/term/notes").asText());
                        assertEquals("example", query.at("/query/bool/filter/1/term/brandKey").asText());
                        int page = searches.getAndIncrement();
                        if (page == 1) assertEquals("id-199", query.path("search_after").get(1).asText());
                        var result = json.createObjectNode();
                        var hits = result.putObject("hits").putArray("hits");
                        for (var row : rows.subList(page == 0 ? 0 : 200, page == 0 ? 200 : 201)) {
                            var hit = hits.addObject();
                            hit.set("_source", json.valueToTree(row));
                            hit.putArray("sort").add(row.name()).add(row.id());
                        }
                        response = json.writeValueAsString(result);
                    }
                } else code = 404;
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(code, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try {
            var index = new ElasticsearchCatalog(catalog, json,
                "http://127.0.0.1:" + server.getAddress().getPort(), "perfume-test");
            index.run(null);
            index.run(null);
            assertEquals(4, batches.get());
            assertEquals(rows, index.search("cedar", "example").orElseThrow());
            assertEquals(2, searches.get());
            failed.set(true);
            assertTrue(index.search("cedar", "example").isEmpty());
        } finally {
            server.stop(0);
        }
    }
}
