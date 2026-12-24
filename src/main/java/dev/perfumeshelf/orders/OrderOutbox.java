package dev.perfumeshelf.orders;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OrderOutbox {
    private final JdbcClient jdbc;

    OrderOutbox(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * Dispatch one committed event. The publisher must return only after acknowledgement.
     * A crash after acknowledgement but before commit can cause redelivery with the same ID.
     */
    @Transactional
    public boolean dispatchOne(Publisher publisher) {
        var pending = jdbc.sql("""
            select id, order_id, event_type, payload::text as payload
            from order_outbox where published_at is null
            order by created_at, id
            limit 1 for update skip locked
            """).query(Event.class).optional();
        if (pending.isEmpty()) return false;
        var event = pending.get();
        publisher.publish(event);
        int updated = jdbc.sql("""
            update order_outbox set published_at = current_timestamp
            where id = :id and published_at is null
            """).param("id", event.id()).update();
        if (updated != 1) throw new IllegalStateException("Outbox event changed during dispatch");
        return true;
    }

    @FunctionalInterface
    interface Publisher {
        void publish(Event event);
    }

    record Event(UUID id, UUID orderId, String eventType, String payload) {}
}
