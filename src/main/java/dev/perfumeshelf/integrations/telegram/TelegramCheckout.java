package dev.perfumeshelf.integrations.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.perfumeshelf.offers.Offers;
import dev.perfumeshelf.orders.Orders;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class TelegramCheckout {
    private final JdbcClient jdbc;
    private final Offers offers;
    private final Orders orders;
    private final ObjectMapper json;

    TelegramCheckout(JdbcClient jdbc, Offers offers, Orders orders, ObjectMapper json) {
        this.jdbc = jdbc;
        this.offers = offers;
        this.orders = orders;
        this.json = json;
    }

    @Transactional
    public JsonNode handle(TelegramUpdate update) {
        int reserved = jdbc.sql("""
            insert into telegram_demo_update(bot_id, update_id, user_id, action, argument)
            values (:bot, :update, :user, :action, :argument)
            on conflict (bot_id, update_id) do nothing
            """).param("bot", update.botId()).param("update", update.updateId()).param("user", update.userId())
            .param("action", update.action().name()).param("argument", update.argument()).update();
        if (reserved == 0) {
            var previous = jdbc.sql("""
                select user_id, action, argument, response::text as response
                from telegram_demo_update where bot_id = :bot and update_id = :update
                """).param("bot", update.botId()).param("update", update.updateId()).query(Receipt.class).single();
            if (previous.userId() != update.userId() || !previous.action().equals(update.action().name())
                || !previous.argument().equals(update.argument()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Conflicting Telegram update");
            try {
                return json.readTree(previous.response());
            } catch (IOException e) {
                throw new IllegalStateException("Invalid stored receipt", e);
            }
        }

        UUID owner = resolveOwner(update.botId(), update.userId());
        JsonNode response = switch (update.action()) {
            case QUOTE -> {
                var quote = offers.quote(owner, update.argument())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No demo offer"));
                yield json.valueToTree(new QuoteReply(quote, "confirm:" + quote.id()));
            }
            case CONFIRM -> {
                UUID quoteId = UUID.fromString(update.argument());
                // Quote-scoped key also makes a second button press safe with a different update ID.
                var result = orders.place(owner, "telegram-" + update.botId() + "-" + quoteId, quoteId);
                yield json.valueToTree(result);
            }
        };
        jdbc.sql("""
            update telegram_demo_update set response = cast(:response as jsonb)
            where bot_id = :bot and update_id = :update
            """).param("response", response.toString()).param("bot", update.botId()).param("update", update.updateId()).update();
        return response;
    }

    private UUID resolveOwner(long bot, long user) {
        return jdbc.sql("""
            insert into telegram_demo_actor(bot_id, user_id, owner_id)
            values (:bot, :user, :owner)
            on conflict (bot_id, user_id) do update set user_id = excluded.user_id
            returning owner_id
            """).param("bot", bot).param("user", user).param("owner", UUID.randomUUID()).query(UUID.class).single();
    }

    private record Receipt(long userId, String action, String argument, String response) {}
    record QuoteReply(Offers.Quote quote, String confirmationData) {}
}
