import java.sql.DriverManager;
import java.util.UUID;

/** Smoke-test-only SQL against a disposable demo database. */
class DemoDatabaseCheck {
    public static void main(String[] args) throws Exception {
        String url = System.getenv("DATABASE_URL");
        String user = System.getenv().getOrDefault("DATABASE_USER", "perfume");
        String password = System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only");
        try (var connection = DriverManager.getConnection(url, user, password)) {
            if (args[0].equals("price")) {
                try (var sql = connection.prepareStatement("""
                    update demo_offer set cost_cents = ? where perfume_id = 'citrus-switch'
                    """)) {
                    sql.setInt(1, Integer.parseInt(args[1]));
                    if (sql.executeUpdate() != 1) throw new AssertionError("Missing smoke offer");
                }
            } else if (args[0].equals("order")) {
                try (var sql = connection.prepareStatement("""
                    select id, amount_cents, currency from demo_order where quote_id = ?
                    """)) {
                    sql.setObject(1, UUID.fromString(args[1]));
                    try (var rows = sql.executeQuery()) {
                        if (!rows.next() || !rows.getObject(1).equals(UUID.fromString(args[2]))
                            || rows.getInt(2) != Integer.parseInt(args[3])
                            || !"USD".equals(rows.getString(3)) || rows.next()) {
                            throw new AssertionError("Expected one durable order at the original price");
                        }
                    }
                }
            } else if (args[0].equals("outbox")) {
                try (var sql = connection.prepareStatement("""
                    select event_type, payload->>'orderId', payload->>'quoteId',
                        payload->>'amountCents', payload->>'currency', published_at
                    from order_outbox where order_id = ?
                    """)) {
                    sql.setObject(1, UUID.fromString(args[1]));
                    try (var rows = sql.executeQuery()) {
                        if (!rows.next() || !"OrderPlaced".equals(rows.getString(1))
                            || !args[1].equals(rows.getString(2)) || !args[2].equals(rows.getString(3))
                            || !args[3].equals(rows.getString(4)) || !"USD".equals(rows.getString(5))
                            || rows.getObject(6) != null || rows.next()) {
                            throw new AssertionError("Expected exactly one pending event with the accepted order price");
                        }
                    }
                }
            } else {
                throw new IllegalArgumentException("Unknown database check");
            }
        }
    }
}
