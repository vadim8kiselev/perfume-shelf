package dev.perfumeshelf.orders;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@Profile("kafka-outbox")
class KafkaConsumerConfiguration {
    @Bean
    DefaultErrorHandler orderConsumerErrorHandler() {
        // Keep the failed offset uncommitted. Invalid records require operator intervention.
        var handler = new DefaultErrorHandler(new FixedBackOff(1000, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.setClassifications(java.util.Map.of(), true);
        return handler;
    }
}
