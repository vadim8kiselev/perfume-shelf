package dev.perfumeshelf.catalog;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("elasticsearch-catalog")
@EnabledIfEnvironmentVariable(named = "CATALOG_TEST_ELASTIC_PORT", matches = "[0-9]+")
@EnabledIfEnvironmentVariable(named = "OUTBOX_TEST_DATABASE_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:.*")
class ElasticsearchCatalogIntegrationTest {
    @Autowired Catalog catalog;
    @Autowired ElasticsearchCatalog index;
    @Autowired JdbcClient jdbc;
    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("OUTBOX_TEST_DATABASE_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("DATABASE_USER", "perfume"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only"));
        properties.add("perfume.catalog.elasticsearch-url", () -> "http://127.0.0.1:" + System.getenv("CATALOG_TEST_ELASTIC_PORT"));
        properties.add("perfume.catalog.elasticsearch-prefix", () -> "perfume-test-" + UUID.randomUUID());
    }

    @Test void indexedSearchMatchesDatabaseFiltersAndServesApi() throws Exception {
        assertEquals(catalog.query("", ""), index.search("", "").orElseThrow());
        assertEquals(catalog.query("cedar", "example atelier"), index.search("cedar", "example atelier").orElseThrow());
        assertTrue(index.search("nonexistent", "").orElseThrow().isEmpty());
        var original = catalog.query("bergamot", "").stream().filter(p -> p.id().equals("citrus-switch")).findFirst().orElseThrow();
        try {
            jdbc.sql("update perfume set description='Changed after indexing' where id='citrus-switch'").update();
            mvc.perform(get("/api/perfumes").param("note", " BERGAMOT ").param("brand", "example atelier"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value("citrus-switch"))
                .andExpect(jsonPath("$[0].description").value(original.description()));
        } finally {
            jdbc.sql("update perfume set description=:description where id='citrus-switch'")
                .param("description", original.description()).update();
        }
    }
}
