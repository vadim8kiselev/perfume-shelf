package dev.perfumeshelf.catalog;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@org.springframework.context.annotation.Import(dev.perfumeshelf.identity.DemoSecurity.class)
@WebMvcTest(CatalogController.class)
class CatalogControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean Catalog catalog;

    @Test void returnsAllNotesOnAMatchingPerfume() throws Exception {
        when(catalog.search("cedar", "")).thenReturn(List.of(
            new Catalog.Perfume("demo", "Demo", "Example", "Fictional", List.of("cedar", "vanilla"))
        ));
        mvc.perform(get("/api/perfumes").param("note", "cedar"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].notes[1]").value("vanilla"));
    }

    @Test void familyFilterPreservesAllNotesAndCombinesFilters() throws Exception {
        when(catalog.search("cedar", "Example")).thenReturn(List.of(
            new Catalog.Perfume("a", "A", "Example", "", List.of("cedar", "vanilla")),
            new Catalog.Perfume("b", "B", "Example", "", List.of("cedar", "lemon"))
        ));
        mvc.perform(get("/api/perfumes").param("note", "cedar").param("brand", "Example")
                .param("family", " Citrus "))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value("b")).andExpect(jsonPath("$[0].notes.length()").value(2));
    }

    @Test void rejectsUnknownFamilyBeforeQuerying() throws Exception {
        mvc.perform(get("/api/perfumes").param("family", "unknown")).andExpect(status().isBadRequest());
        verifyNoInteractions(catalog);
    }

    @Test void limitsNoteLengthBeforeQuerying() throws Exception {
        mvc.perform(get("/api/perfumes").param("note", "x".repeat(81)))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(catalog);
    }

    @Test void combinesBrandAndNote() throws Exception {
        when(catalog.search("cedar", "Example Atelier")).thenReturn(List.of(
            new Catalog.Perfume("demo", "Demo", "Example Atelier", "Fictional", List.of("cedar"))
        ));
        mvc.perform(get("/api/perfumes").param("note", "cedar").param("brand", "Example Atelier"))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].brand").value("Example Atelier"));
    }

    @Test void limitsBrandLengthBeforeQuerying() throws Exception {
        mvc.perform(get("/api/perfumes").param("brand", "x".repeat(81))).andExpect(status().isBadRequest());
        verifyNoInteractions(catalog);
    }

    @Test void sendsEmptyFilterByDefault() throws Exception {
        when(catalog.search("", "")).thenReturn(List.of());
        mvc.perform(get("/api/perfumes")).andExpect(status().isOk()).andExpect(content().json("[]"));
    }
}
