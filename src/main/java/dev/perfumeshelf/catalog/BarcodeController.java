package dev.perfumeshelf.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class BarcodeController {
    private final BarcodeCatalog catalog;
    BarcodeController(BarcodeCatalog catalog) { this.catalog = catalog; }

    @GetMapping("/api/perfumes/barcode")
    BarcodeCatalog.Candidate find(@RequestParam String code) {
        try {
            return catalog.find(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown barcode"));
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage());
        }
    }
}
