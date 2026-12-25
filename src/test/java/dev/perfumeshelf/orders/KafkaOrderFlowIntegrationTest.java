package dev.perfumeshelf.orders;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
    "perfume.orders.poll-ms=100", "perfume.orders.topic=perfume.orders.integration.v1"
})
@ActiveProfiles("kafka-outbox")
@EmbeddedKafka(partitions = 1, topics = "perfume.orders.integration.v1",
    bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@EnabledIfEnvironmentVariable(named = "OUTBOX_TEST_DATABASE_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:.*")
class KafkaOrderFlowIntegrationTest {
    @Autowired JdbcClient jdbc;
    @Autowired Orders orders;
    @Autowired KafkaOrderPublisher publisher;
    @Autowired OrderEventProjection projection;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", () -> System.getenv("OUTBOX_TEST_DATABASE_URL"));
        p.add("spring.datasource.username", () -> System.getenv().getOrDefault("DATABASE_USER", "perfume"));
        p.add("spring.datasource.password", () -> System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only"));
    }

    @Test void orderSurvivesBrokerRoundTripAndDuplicateDelivery() throws Exception {
        var owner = UUID.randomUUID();
        var quote = UUID.randomUUID();
        jdbc.sql("""
            insert into demo_quote(id, owner_id, perfume_id, seller, amount_cents, currency)
            values (:id, :owner, 'citrus-switch', 'Demo Shop', 6000, 'USD')
            """).param("id", quote).param("owner", owner).update();
        var order = orders.place(owner, "kafka-test", quote).order();
        try {
            await(() -> count(order.id()) == 1 && jdbc.sql("""
                select count(*) from order_outbox where order_id=:id and published_at is not null
                """).param("id", order.id()).query(Integer.class).single() == 1);
            var event = jdbc.sql("""
                select id, order_id, event_type, payload::text as payload from order_outbox where order_id=:id
                """).param("id", order.id()).query(OrderOutbox.Event.class).single();
            publisher.publish(event);
            var markerOrder = UUID.randomUUID();
            var markerEvent = UUID.randomUUID();
            publisher.publish(new OrderOutbox.Event(markerEvent, markerOrder, "OrderPlaced",
                """
                {"orderId":"%s","quoteId":"%s","amountCents":100,"currency":"USD"}
                """.formatted(markerOrder, UUID.randomUUID())));
            await(() -> count(markerOrder) == 1);
            assertEquals(1, count(order.id()));
            var received = jdbc.sql("select amount_cents from received_order_event where order_id=:id")
                .param("id", order.id()).query(Integer.class).single();
            assertEquals(6000, received);
            assertThrows(IllegalStateException.class, () -> projection.record(
                new OrderEventProjection.Received(event.id(), order.id(), quote, 999, "USD")));
            assertEquals(6000, jdbc.sql("select amount_cents from received_order_event where order_id=:id")
                .param("id", order.id()).query(Integer.class).single());
            jdbc.sql("delete from received_order_event where order_id=:id").param("id", markerOrder).update();
        } finally {
            jdbc.sql("delete from received_order_event where order_id=:id").param("id", order.id()).update();
            jdbc.sql("delete from order_outbox where order_id=:id").param("id", order.id()).update();
            jdbc.sql("delete from demo_order where id=:id").param("id", order.id()).update();
            jdbc.sql("delete from demo_quote where id=:id").param("id", quote).update();
        }
    }

    private int count(UUID order) {
        return jdbc.sql("select count(*) from received_order_event where order_id=:id")
            .param("id", order).query(Integer.class).single();
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(100);
        assertTrue(condition.getAsBoolean(), "Kafka round trip timed out");
    }
}
