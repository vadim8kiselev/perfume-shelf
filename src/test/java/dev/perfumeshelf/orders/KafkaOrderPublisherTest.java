package dev.perfumeshelf.orders;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class KafkaOrderPublisherTest {
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final ObjectMapper json = new ObjectMapper();
    private final KafkaOrderPublisher publisher = new KafkaOrderPublisher(kafka, json, "perfume.orders.v1");
    private final OrderOutbox.Event event = new OrderOutbox.Event(UUID.randomUUID(), UUID.randomUUID(),
        "OrderPlaced", "{\"amountCents\":6000,\"currency\":\"USD\"}");

    @Test void publishesVersionedEventWithStableIdentity() throws Exception {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));
        publisher.publish(event);
        publisher.publish(event);
        @SuppressWarnings("unchecked")
        var records = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka, times(2)).send(records.capture());
        for (var record : records.getAllValues()) {
            assertEquals("perfume.orders.v1", record.topic());
            assertEquals(event.orderId().toString(), record.key());
            var body = json.readTree((String) record.value());
            assertEquals(event.id().toString(), body.get("eventId").asText());
            assertEquals("OrderPlaced", body.get("eventType").asText());
            assertEquals(1, body.get("version").asInt());
            assertEquals(6000, body.get("payload").get("amountCents").asInt());
        }
    }

    @Test void failedAcknowledgementIsPropagated() {
        when(kafka.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("offline")));
        assertThrows(IllegalStateException.class, () -> publisher.publish(event));
    }
}
