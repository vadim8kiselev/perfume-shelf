package dev.perfumeshelf.orders;

import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@Profile("kafka-outbox")
class KafkaOrderRelay {
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(KafkaOrderRelay.class);
    private final OrderOutbox outbox;
    private final KafkaOrderPublisher publisher;

    KafkaOrderRelay(OrderOutbox outbox, KafkaOrderPublisher publisher) {
        this.outbox = outbox;
        this.publisher = publisher;
    }

    @Scheduled(fixedDelayString = "${perfume.orders.poll-ms:1000}")
    void relay() {
        try {
            for (int i = 0; i < 20 && outbox.dispatchOne(publisher); i++) {
                // Each acknowledged event commits in its own transaction.
            }
        } catch (RuntimeException e) {
            LOG.warn("Order event publication failed; pending event will be retried: {}", e.getMessage());
        }
    }
}
