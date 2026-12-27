package dev.perfumeshelf.integrations.telegram;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Local-only test transport. No bot token, Telegram network call or public webhook. */
@Component
@Profile("telegram-fixture")
class TelegramFixtureRunner implements ApplicationRunner {
    private final ApplicationContext context;
    private final TelegramCheckout checkout;
    private final ObjectMapper json;
    private final String file;
    private final long botId;

    TelegramFixtureRunner(ApplicationContext context, TelegramCheckout checkout, ObjectMapper json,
                          @Value("${shelf.telegram.fixture:}") String file,
                          @Value("${shelf.telegram.bot-id:0}") long botId) {
        this.context = context;
        this.checkout = checkout;
        this.json = json;
        this.file = file;
        this.botId = botId;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (context instanceof WebServerApplicationContext || file.isBlank() || botId <= 0)
            throw new IllegalArgumentException("Use a local fixture and synthetic bot ID in non-web mode");
        byte[] bytes;
        try (var input = Files.newInputStream(Path.of(file))) {
            bytes = input.readNBytes(65537);
        }
        if (bytes.length > 65536) throw new IllegalArgumentException("Update exceeds 64 KiB");
        JsonNode update = json.readerFor(JsonNode.class)
            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .readValue(bytes);
        var result = checkout.handle(TelegramUpdate.parse(botId, update));
        System.out.println("TELEGRAM_FIXTURE_RESULT " + result);
    }
}
