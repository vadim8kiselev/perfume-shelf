package dev.perfumeshelf.catalog;

import java.util.List;
import java.io.IOException;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class LabelController {
    private final LabelCatalog catalog;
    private final LabelOcr ocr;
    LabelController(LabelCatalog catalog, LabelOcr ocr) { this.catalog = catalog; this.ocr = ocr; }

    @PostMapping(value="/api/perfumes/label/image", consumes="multipart/form-data")
    List<LabelCatalog.Candidate> scan(@RequestPart("image") MultipartFile image) {
        if (image.isEmpty() || image.getSize() > DemoImage.MAX_BYTES)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image must be at most 2 MiB");
        try {
            String text = ocr.read(image.getBytes());
            return text.isBlank() ? List.of() : catalog.find(text);
        } catch (IOException | IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or unsupported image");
        }
    }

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
