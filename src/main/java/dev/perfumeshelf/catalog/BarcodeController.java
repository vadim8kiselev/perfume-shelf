package dev.perfumeshelf.catalog;

import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class BarcodeController {
    private final BarcodeCatalog catalog;
    BarcodeController(BarcodeCatalog catalog) { this.catalog = catalog; }

    @PostMapping(value="/api/perfumes/barcode/image", consumes="multipart/form-data")
    BarcodeCatalog.Candidate scan(@RequestPart("image") MultipartFile image) {
        if (image.isEmpty() || image.getSize() > BarcodeImage.MAX_BYTES)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image must be at most 2 MiB");
        try {
            String code = BarcodeImage.decode(image.getBytes())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No readable barcode"));
            return find(code);
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or unsupported image");
        }
    }

    @GetMapping("/api/perfumes/barcode")
    BarcodeCatalog.Candidate find(@RequestParam String code) {
        try {
            return catalog.find(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown barcode"));
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage());
        }
    }
}
