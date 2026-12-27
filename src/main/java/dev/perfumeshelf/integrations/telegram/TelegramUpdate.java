package dev.perfumeshelf.integrations.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;

/** A normalized update from the trusted fixture transport, not proof of a real Telegram identity. */
record TelegramUpdate(long botId, long updateId, long userId, Action action, String argument) {
    enum Action { QUOTE, CONFIRM }

    static TelegramUpdate parse(long botId, JsonNode update) {
        if (botId <= 0 || !update.isObject()) throw new IllegalArgumentException("Invalid bot or update");
        long updateId = positiveId(update, "update_id", true);
        var message = update.path("message");
        var callback = update.path("callback_query");
        if (message.isObject() == callback.isObject()) throw new IllegalArgumentException("One supported update required");
        if (message.isObject()) {
            long user = human(message.path("from"));
            privateChat(message.path("chat"), user);
            String text = message.path("text").asText();
            if (!text.matches("/quote [a-z0-9-]{1,80}")) throw new IllegalArgumentException("Expected /quote fragrance-id");
            return new TelegramUpdate(botId, updateId, user, Action.QUOTE, text.substring(7));
        }
        long user = human(callback.path("from"));
        var origin = callback.path("message");
        privateChat(origin.path("chat"), user);
        var sender = origin.path("from");
        if (positiveId(sender, "id", false) != botId || !sender.path("is_bot").isBoolean() || !sender.path("is_bot").asBoolean())
            throw new IllegalArgumentException("Confirmation must reference the configured bot");
        String data = callback.path("data").asText();
        if (!data.startsWith("confirm:")) throw new IllegalArgumentException("Explicit confirmation required");
        var quote = UUID.fromString(data.substring(8));
        if (!quote.toString().equals(data.substring(8))) throw new IllegalArgumentException("Invalid quote ID");
        return new TelegramUpdate(botId, updateId, user, Action.CONFIRM, quote.toString());
    }

    private static long human(JsonNode from) {
        if (!from.path("is_bot").isBoolean() || from.path("is_bot").asBoolean())
            throw new IllegalArgumentException("Expected a human sender");
        return positiveId(from, "id", false);
    }

    private static void privateChat(JsonNode chat, long user) {
        if (!"private".equals(chat.path("type").asText()) || positiveId(chat, "id", false) != user)
            throw new IllegalArgumentException("Expected the sender's private chat");
    }

    private static long positiveId(JsonNode source, String key, boolean allowZero) {
        var value = source.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < (allowZero ? 0 : 1))
            throw new IllegalArgumentException("Invalid " + key);
        return value.longValue();
    }
}
