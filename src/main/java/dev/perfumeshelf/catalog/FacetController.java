package dev.perfumeshelf.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class FacetController {
    private final CatalogFacets facets;
    FacetController(CatalogFacets facets) { this.facets = facets; }

    @GetMapping("/api/perfumes/facets")
    CatalogFacets.Facets find(@RequestParam(defaultValue="") String note, @RequestParam(defaultValue="") String brand,
                              @RequestParam(defaultValue="") String family) {
        if (note.length() > 80 || brand.length() > 80)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filters must be at most 80 characters long");
        return facets.find(note, brand, NoteFamily.notesFor(family));
    }
}
