import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Offline, loopback-only projection of synthetic catalog reference records. */
class SyncDemoCatalog {
    private static final Set<String> TABLES = Set.of("perfume", "perfume_note", "perfume_barcode");
    private static final Set<String> BRANDS = Set.of("Example Atelier", "Fictional Studio",
        "Imaginary House", "Paper & Petal");
    record Table(String name, String columns, int width) {
        String select() { return "select " + columns + " from public." + name
            + " order by " + columns.replace(", ", " collate \"C\", ") + " collate \"C\""; }
        String insert() { return "insert into public." + name + " (" + columns
            + ") values (" + String.join(",", java.util.Collections.nCopies(width, "?")) + ")"; }
    }
    private static final List<Table> ORDER = List.of(
        new Table("perfume", "id, name, brand, description", 4),
        new Table("perfume_note", "perfume_id, note", 2),
        new Table("perfume_barcode", "gtin, perfume_id", 2));

    record Snapshot(List<List<List<String>>> rows) {
        String version() throws Exception {
            var digest = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < rows.size(); i++) {
                update(digest, ORDER.get(i).name());
                update(digest, Integer.toString(rows.get(i).size()));
                for (var row : rows.get(i))
                    for (var value : row) update(digest, value);
            }
            return HexFormat.of().formatHex(digest.digest());
        }
        private static void update(MessageDigest digest, String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
            digest.update(bytes);
        }
    }

    private static Snapshot read(Connection connection) throws Exception {
        var tables = new ArrayList<List<List<String>>>();
        for (var table : ORDER) {
            var records = new ArrayList<List<String>>();
            try (var query = connection.createStatement(); var rows = query.executeQuery(table.select())) {
                while (rows.next()) {
                    if (records.size() >= 1000) throw new IllegalStateException("Demo catalog limit exceeded");
                    var record = new ArrayList<String>();
                    for (int i = 1; i <= table.width(); i++) record.add(rows.getString(i));
                    records.add(List.copyOf(record));
                }
            }
            tables.add(List.copyOf(records));
        }
        return new Snapshot(List.copyOf(tables));
    }

    private static void requireSynthetic(Snapshot snapshot) {
        var perfumes = snapshot.rows().get(0);
        if (perfumes.isEmpty() || perfumes.size() > 100 ||
            perfumes.stream().anyMatch(row -> !BRANDS.contains(row.get(2))) ||
            snapshot.rows().get(2).stream().anyMatch(row -> !row.get(0).startsWith("020"))) {
            throw new IllegalStateException("Expected nonempty synthetic demo catalog");
        }
        var ids = new TreeSet<String>();
        for (var row : perfumes) ids.add(row.get(0));
        var noted = new TreeSet<String>();
        for (var row : snapshot.rows().get(1)) noted.add(row.get(0));
        if (!ids.equals(noted)) throw new IllegalStateException("Every demo perfume needs notes");
    }

    private static Set<String> tables(Connection connection) throws Exception {
        var names = new TreeSet<String>();
        try (var sql = connection.createStatement();
             var rows = sql.executeQuery("select table_name from information_schema.tables where table_schema='public' and table_type='BASE TABLE'")) {
            while (rows.next()) names.add(rows.getString(1));
        }
        return names;
    }

    private static boolean hasNonPublicData(Connection connection) throws Exception {
        try (var sql = connection.createStatement(); var rows = sql.executeQuery("""
            select exists(select 1 from information_schema.tables
                where table_schema not in ('public', 'information_schema', 'pg_catalog')
                and table_schema not like 'pg_temp_%'
                and table_schema not like 'pg_toast%')
            """)) {
            rows.next();
            return rows.getBoolean(1);
        }
    }

    private static void replace(Connection target, Snapshot snapshot) throws Exception {
        try (var sql = target.createStatement()) {
            for (var table : ORDER.reversed()) sql.executeUpdate("delete from public." + table.name());
        }
        for (int i = 0; i < ORDER.size(); i++) {
            try (var sql = target.prepareStatement(ORDER.get(i).insert())) {
                for (var row : snapshot.rows().get(i)) {
                    for (int col = 0; col < row.size(); col++) sql.setString(col + 1, row.get(col));
                    sql.addBatch();
                }
                sql.executeBatch();
            }
        }
        if (!snapshot.equals(read(target))) throw new IllegalStateException("Projection mismatch");
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !args[0].equals("--apply-demo"))
            throw new IllegalArgumentException("Stop demo services, then pass --apply-demo");
        String sourceUrl = System.getenv("DATABASE_URL");
        String targetUrl = System.getenv("CATALOG_DATABASE_URL");
        if (sourceUrl == null || targetUrl == null || sourceUrl.equals(targetUrl)
            || !sourceUrl.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/perfume(?:_[a-z0-9_]+)?")
            || !targetUrl.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/perfume_catalog(?:_[a-z0-9_]+)?"))
            throw new IllegalArgumentException("Use distinct explicit loopback demo database URLs");
        String user = System.getenv().getOrDefault("DATABASE_USER", "perfume");
        String password = System.getenv().getOrDefault("DATABASE_PASSWORD", "local-demo-only");
        Snapshot snapshot;
        try (var source = DriverManager.getConnection(sourceUrl, user, password)) {
            source.setReadOnly(true);
            source.setAutoCommit(false);
            source.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            if (!tables(source).containsAll(TABLES) || !tables(source).contains("demo_offer"))
                throw new IllegalStateException("Source must be the core demo database");
            snapshot = read(source);
            requireSynthetic(snapshot);
            source.commit();
        }
        try (var target = DriverManager.getConnection(targetUrl, user, password)) {
            target.setAutoCommit(false);
            try {
                if (!tables(target).equals(TABLES) || hasNonPublicData(target))
                    throw new IllegalStateException("Expected catalog-only target");
                try (var sql = target.createStatement()) {
                    sql.execute("set local lock_timeout = '5s'");
                    sql.execute("lock table public.perfume, public.perfume_note, public.perfume_barcode in access exclusive mode");
                }
                var previous = read(target);
                if (!previous.rows().get(0).isEmpty()) requireSynthetic(previous);
                boolean changed = !previous.equals(snapshot);
                if (changed) replace(target, snapshot);
                target.commit();
                System.out.printf("catalog-v1 sha256=%s perfumes=%d notes=%d barcodes=%d changed=%s%n",
                    snapshot.version(), snapshot.rows().get(0).size(), snapshot.rows().get(1).size(),
                    snapshot.rows().get(2).size(), changed);
            } catch (Exception failure) {
                target.rollback();
                throw failure;
            }
        }
    }
}
