package dev.perfumeshelf.orders;

import dev.perfumeshelf.identity.DemoActor;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class OrderController {
    private final Orders orders;

    OrderController(Orders orders) { this.orders = orders; }

    @PostMapping(value = "/api/demo-orders", consumes = "application/json")
    ResponseEntity<Orders.Order> place(@RequestHeader("Idempotency-Key") String key,
                                      @RequestBody OrderRequest input, HttpServletRequest request) {
        if (!key.matches("[A-Za-z0-9_-]{1,100}") || input.quoteId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid key and quote required");
        }
        UUID owner = DemoActor.existing(request);
        if (owner == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown quote");
        var result = orders.place(owner, key, input.quoteId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
            .cacheControl(CacheControl.noStore()).body(result.order());
    }

    @GetMapping("/api/demo-orders")
    ResponseEntity<List<Orders.OrderSummary>> list(@RequestParam(defaultValue = "20") int limit,
                                                   HttpServletRequest request) {
        if (limit < 1 || limit > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Limit must be between 1 and 100");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(orders.list(DemoActor.existing(request), limit));
    }

    @GetMapping("/api/demo-orders/{id}")
    ResponseEntity<Orders.Order> find(@PathVariable UUID id, HttpServletRequest request) {
        return orders.find(DemoActor.existing(request), id)
            .map(order -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(order))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown order"));
    }

    record OrderRequest(UUID quoteId) {}
}
