package dev.perfumeshelf.orders;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Profile("kafka-outbox")
class OrderEventConsumer {
    private final ObjectMapper json;
    private final OrderEventProjection projection;

    OrderEventConsumer(ObjectMapper json, OrderEventProjection projection) {
        this.json = json;
        this.projection = projection;
    }

    @KafkaListener(topics = "${perfume.orders.topic:perfume.orders.v1}",
        groupId = "${perfume.orders.consumer-group:perfume-order-projection-v1}")
    void consume(org.apache.kafka.clients.consumer.ConsumerRecord<String, String> record) {
        try {
            var body = json.readTree(record.value());
            if (body == null || !"OrderPlaced".equals(body.path("eventType").asText())
                || !body.path("version").isIntegralNumber() || body.path("version").asInt() != 1)
                throw new IllegalArgumentException("Unsupported order event");
            var payload = body.path("payload");
            var orderId = uuid(payload, "orderId");
            var amount = payload.path("amountCents");
            if (!orderId.toString().equals(record.key()) || !amount.isIntegralNumber()
                || !amount.canConvertToInt() || amount.intValue() <= 0
                || !"USD".equals(payload.path("currency").asText()))
                throw new IllegalArgumentException("Invalid order event payload");
            projection.record(new OrderEventProjection.Received(uuid(body, "eventId"), orderId,
                uuid(payload, "quoteId"), amount.intValue(), "USD"));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid order event JSON", e);
        }
    }

    private static UUID uuid(JsonNode node, String field) {
        var value = node.path(field).asText();
        var id = UUID.fromString(value);
        if (!id.toString().equals(value)) throw new IllegalArgumentException("Invalid " + field);
        return id;
    }
}
