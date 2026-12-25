package dev.perfumeshelf.orders;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderEventConsumerTest {
    private final OrderEventProjection projection = mock(OrderEventProjection.class);
    private final OrderEventConsumer consumer = new OrderEventConsumer(new ObjectMapper(), projection);
    private final UUID event = UUID.randomUUID(), order = UUID.randomUUID(), quote = UUID.randomUUID();

    private String body() {
        return """
            {"eventId":"%s","eventType":"OrderPlaced","version":1,"payload":{
            "orderId":"%s","quoteId":"%s","amountCents":6000,"currency":"USD"}}
            """.formatted(event, order, quote);
    }

    private void consume(String key, String payload) {
        consumer.consume(new ConsumerRecord<>("orders", 0, 0, key, payload));
    }

    @Test void validEventIsProjected() {
        consume(order.toString(), body());
        verify(projection).record(new OrderEventProjection.Received(event, order, quote, 6000, "USD"));
    }

    @Test void invalidVersionKeyAndAmountAreRejectedBeforeStorage() {
        assertThrows(IllegalArgumentException.class, () -> consume(order.toString(), body().replace("\"version\":1", "\"version\":2")));
        assertThrows(IllegalArgumentException.class, () -> consume(UUID.randomUUID().toString(), body()));
        assertThrows(IllegalArgumentException.class, () -> consume(order.toString(), body().replace("6000", "0")));
        verifyNoInteractions(projection);
    }
}
