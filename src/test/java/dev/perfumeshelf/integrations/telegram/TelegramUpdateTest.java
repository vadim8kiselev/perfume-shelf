package dev.perfumeshelf.integrations.telegram;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TelegramUpdateTest {
    private final ObjectMapper json = new ObjectMapper();
    private static final String QUOTE = """
        {"update_id":123,"message":{"from":{"id":5000000001,"is_bot":false},
         "chat":{"id":5000000001,"type":"private"},"text":"/quote citrus-switch"}}
        """;
    private static final String CONFIRM = """
        {"update_id":124,"callback_query":{"from":{"id":5000000001,"is_bot":false},
         "message":{"from":{"id":9000000001,"is_bot":true},"chat":{"id":5000000001,"type":"private"}},
         "data":"confirm:12345678-1234-1234-1234-123456789abc"}}
        """;

    @Test void preservesLongIdsAndRecognizesExplicitConfirmation() throws Exception {
        var quote = TelegramUpdate.parse(9000000001L, json.readTree(QUOTE));
        assertEquals(5000000001L, quote.userId());
        assertEquals(123L, quote.updateId());
        assertEquals(TelegramUpdate.Action.QUOTE, quote.action());
        assertEquals("citrus-switch", quote.argument());
        assertEquals(TelegramUpdate.Action.CONFIRM, TelegramUpdate.parse(9000000001L, json.readTree(CONFIRM)).action());
    }

    @Test void rejectsNonPrivateAndImpersonatedUpdates() throws Exception {
        for (String invalid : new String[] {
                QUOTE.replace("private", "group"),
                QUOTE.replace("5000000001,\"type", "5000000002,\"type"),
                QUOTE.replace("false", "true"),
                QUOTE.replace("123,", "\"123\","),
                QUOTE.replace("/quote citrus-switch", "/buy citrus-switch"),
                CONFIRM.replace("9000000001", "9000000002"),
                CONFIRM.replace("confirm:", "cancel:") }) {
            assertThrows(IllegalArgumentException.class, () -> TelegramUpdate.parse(9000000001L, json.readTree(invalid)));
        }
    }
}
