package dev.perfumeshelf.catalog;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class LabelController {
    private final LabelCatalog catalog;
    LabelController(LabelCatalog catalog) { this.catalog = catalog; }

    @PostMapping(value="/api/perfumes/label", consumes="application/json")
    List<LabelCatalog.Candidate> find(@RequestBody LabelInput input) {
        try {
            return catalog.find(input.text());
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalid.getMessage());
        }
    }

    record LabelInput(String text) {}
}
