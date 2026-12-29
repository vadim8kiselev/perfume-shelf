package dev.perfumeshelf.catalog;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class CatalogController {
    private final Catalog catalog;

    CatalogController(Catalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/perfumes")
    List<Catalog.Perfume> browse(@RequestParam(name = "note", defaultValue = "") String note,
                                 @RequestParam(name = "brand", defaultValue = "") String brand,
                                 @RequestParam(name = "family", defaultValue = "") String family) {
        if (note.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Note must be at most 80 characters");
        }
        if (brand.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Brand must be at most 80 characters");
        }
        var familyNotes = NoteFamily.notesFor(family);
        // Preserve the same bounded catalog query/cache/index contract and all notes on each result.
        var matches = catalog.search(note, brand);
        return familyNotes.isEmpty() ? matches : matches.stream()
            .filter(item -> item.notes().stream().anyMatch(familyNotes::contains)).toList();
    }
}
