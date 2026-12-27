package dev.perfumeshelf.orders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Orders {
    private static final String COLUMNS = "id, quote_id, amount_cents, currency";
    private final JdbcClient jdbc;

    Orders(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    public Result place(UUID owner, String key, UUID quoteId) {
        // Unique constraints serialize competing requests; no application lock.
        var created = jdbc.sql("""
            insert into demo_order(id, owner_id, quote_id, request_key, amount_cents, currency)
            select :id, owner_id, id, :key, amount_cents, currency
            from demo_quote where owner_id = :owner and id = :quote
            on conflict do nothing
            returning
            """ + COLUMNS).param("id", UUID.randomUUID()).param("owner", owner)
            .param("key", key).param("quote", quoteId).query(Order.class).optional();
        if (created.isPresent()) {
            var order = created.get();
            jdbc.sql("""
                insert into order_outbox(id, order_id, event_type, payload)
                values (:id, :order, 'OrderPlaced', jsonb_build_object(
                    'orderId', cast(:order as text), 'quoteId', cast(:quote as text),
                    'amountCents', cast(:amount as integer), 'currency', cast(:currency as text)))
                """).param("id", UUID.randomUUID()).param("order", order.id())
                .param("quote", order.quoteId()).param("amount", order.amountCents())
                .param("currency", order.currency()).update();
            return new Result(order, true);
        }

        // A separate READ COMMITTED statement observes a winning concurrent insert.
        var existing = jdbc.sql("select " + COLUMNS + " from demo_order where owner_id = :owner and request_key = :key")
            .param("owner", owner).param("key", key).query(Order.class).optional();
        if (existing.isPresent()) {
            if (!existing.get().quoteId().equals(quoteId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key already used");
            }
            return new Result(existing.get(), false);
        }
        boolean known = jdbc.sql("select exists(select 1 from demo_quote where owner_id = :owner and id = :quote)")
            .param("owner", owner).param("quote", quoteId).query(Boolean.class).single();
        if (!known) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown quote");
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Quote already ordered");
    }

    List<OrderSummary> list(UUID owner, int limit) {
        if (owner == null) return List.of();
        return jdbc.sql("""
            select id, quote_id, amount_cents, currency, created_at
            from demo_order where owner_id = :owner
            order by created_at desc nulls last, id
            limit :limit
            """).param("owner", owner).param("limit", limit).query(OrderSummary.class).list();
    }

    Optional<Order> find(UUID owner, UUID id) {
        if (owner == null) return Optional.empty();
        return jdbc.sql("select " + COLUMNS + " from demo_order where owner_id = :owner and id = :id")
            .param("owner", owner).param("id", id).query(Order.class).optional();
    }

    record OrderSummary(UUID id, UUID quoteId, int amountCents, String currency, OffsetDateTime createdAt) {}
    public record Order(UUID id, UUID quoteId, int amountCents, String currency) {}
    public record Result(Order order, boolean created) {}
}
