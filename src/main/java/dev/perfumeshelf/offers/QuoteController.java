package dev.perfumeshelf.offers;

import dev.perfumeshelf.identity.DemoActor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class QuoteController {
    private final Offers offers;

    QuoteController(Offers offers) { this.offers = offers; }

    @GetMapping("/api/offers/{perfumeId}")
    ResponseEntity<Offers.Offer> findOffer(@PathVariable String perfumeId) {
        return offers.find(perfumeId)
            .map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No demo offer"));
    }

    @PostMapping(value = "/api/quotes", consumes = "application/json")
    ResponseEntity<Offers.Quote> quote(@RequestBody QuoteRequest input, HttpServletRequest request) {
        if (input.perfumeId() == null || input.perfumeId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fragrance is required");
        }
        return offers.quote(DemoActor.ensure(request), input.perfumeId())
            .map(value -> ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(value))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No demo offer"));
    }

    record QuoteRequest(String perfumeId) {}
}
