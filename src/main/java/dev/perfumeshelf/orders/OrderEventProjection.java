package dev.perfumeshelf.orders;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrderEventProjection {
    private final JdbcClient jdbc;

    OrderEventProjection(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    public void record(Received event) {
        int inserted = jdbc.sql("""
            insert into received_order_event(event_id, order_id, quote_id, amount_cents, currency)
            values (:event, :order, :quote, :amount, :currency)
            on conflict (event_id) do nothing
            """).param("event", event.eventId()).param("order", event.orderId())
            .param("quote", event.quoteId()).param("amount", event.amountCents())
            .param("currency", event.currency()).update();
        if (inserted == 0) {
            var existing = jdbc.sql("""
                select event_id, order_id, quote_id, amount_cents, currency
                from received_order_event where event_id = :id
                """).param("id", event.eventId()).query(Received.class).single();
            if (!existing.equals(event))
                throw new IllegalStateException("Conflicting order event ID: " + event.eventId());
        }
    }

    record Received(UUID eventId, UUID orderId, UUID quoteId, int amountCents, String currency) {}
}
