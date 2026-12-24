package dev.perfumeshelf.orders;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfEnvironmentVariable(named = "OUTBOX_TEST_DATABASE_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:.*")
class OrderOutboxIntegrationTest {
    @Autowired JdbcClient jdbc;
    @Autowired Orders orders;
    @Autowired OrderOutbox outbox;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> System.getenv("OUTBOX_TEST_DATABASE_URL"));
        properties.add("spring.datasource.username", () -> System.getenv().getOrDefault("DATABASE_USER", "perfume"));
        properties.add("spring.datasource.password", () -> System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only"));
    }

    @Test void retriesFailedDeliveryAndSkipsLockedRows() throws Exception {
        assertEquals(0, pendingCount(), "Use a fresh disposable database");
        var owner = UUID.randomUUID();
        var firstQuote = quote(owner);
        var secondQuote = quote(owner);
        var first = orders.place(owner, "first", firstQuote).order();
        var second = orders.place(owner, "second", secondQuote).order();
        try {
            assertEquals(2, pendingCount());
            var failed = new HashSet<UUID>();
            assertThrows(IllegalStateException.class, () -> outbox.dispatchOne(event -> {
                failed.add(event.id());
                throw new IllegalStateException("simulated broker outage");
            }));
            assertEquals(2, pendingCount());
            var locked = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            Set<UUID> delivered = java.util.concurrent.ConcurrentHashMap.newKeySet();
            Set<UUID> deliveredOrders = java.util.concurrent.ConcurrentHashMap.newKeySet();
            try (var executor = Executors.newFixedThreadPool(2)) {
                var slow = executor.submit(() -> outbox.dispatchOne(event -> {
                    delivered.add(event.id());
                    deliveredOrders.add(event.orderId());
                    locked.countDown();
                    try {
                        if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(e);
                    }
                }));
                try {
                    assertTrue(locked.await(5, TimeUnit.SECONDS));
                    var fast = executor.submit(() -> outbox.dispatchOne(event -> {
                        delivered.add(event.id());
                        deliveredOrders.add(event.orderId());
                        assertEquals("OrderPlaced", event.eventType());
                        assertTrue(event.payload().contains("amountCents"));
                    }));
                    assertTrue(fast.get(5, TimeUnit.SECONDS));
                } finally {
                    release.countDown();
                }
                assertTrue(slow.get(5, TimeUnit.SECONDS));
            }
            assertTrue(delivered.containsAll(failed), "Retry must preserve the event ID");
            assertEquals(2, delivered.size());
            assertEquals(Set.of(first.id(), second.id()), deliveredOrders);
            assertEquals(0, pendingCount());
            assertFalse(outbox.dispatchOne(event -> fail("No pending events")));
        } finally {
            jdbc.sql("delete from order_outbox where order_id in (:first, :second)")
                .param("first", first.id()).param("second", second.id()).update();
            jdbc.sql("delete from demo_order where owner_id = :owner").param("owner", owner).update();
            jdbc.sql("delete from demo_quote where owner_id = :owner").param("owner", owner).update();
        }
    }

    private int pendingCount() {
        return jdbc.sql("select count(*) from order_outbox where published_at is null").query(Integer.class).single();
    }

    private UUID quote(UUID owner) {
        var id = UUID.randomUUID();
        jdbc.sql("""
            insert into demo_quote(id, owner_id, perfume_id, seller, amount_cents, currency)
            values (:id, :owner, 'citrus-switch', 'Demo Sample Shop', 6000, 'USD')
            """).param("id", id).param("owner", owner).update();
        return id;
    }
}
