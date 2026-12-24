package dev.perfumeshelf.orders;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("kafka-outbox")
class KafkaOrderPublisher implements OrderOutbox.Publisher {
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String topic;

    KafkaOrderPublisher(KafkaTemplate<String, String> kafka, ObjectMapper json,
                        @Value("${perfume.orders.topic:perfume.orders.v1}") String topic) {
        this.kafka = kafka;
        this.json = json;
        this.topic = topic;
    }

    @Override
    public void publish(OrderOutbox.Event event) {
        try {
            var envelope = json.createObjectNode();
            envelope.put("eventId", event.id().toString());
            envelope.put("eventType", event.eventType());
            envelope.put("version", 1);
            envelope.set("payload", json.readTree(event.payload()));
            var record = new ProducerRecord<>(topic, event.orderId().toString(), json.writeValueAsString(envelope));
            kafka.send(record).get(8, TimeUnit.SECONDS);
        } catch (JsonProcessingException | ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Could not publish order event " + event.id(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted publishing order event " + event.id(), e);
        }
    }
}
