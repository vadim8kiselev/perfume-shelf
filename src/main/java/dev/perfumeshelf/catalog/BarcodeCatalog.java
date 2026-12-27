package dev.perfumeshelf.catalog;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class BarcodeCatalog {
    private final JdbcClient jdbc;

    BarcodeCatalog(JdbcClient jdbc) { this.jdbc = jdbc; }

    Optional<Candidate> find(String code) {
        var canonical = normalize(code);
        return jdbc.sql("""
            select p.id, p.name, p.brand, b.gtin as barcode from perfume_barcode b
            join perfume p on p.id = b.perfume_id where b.gtin = :gtin
            """).param("gtin", canonical).query(Candidate.class).optional();
    }

    static String normalize(String code) {
        String value = code.strip();
        if (!value.matches("(?:[0-9]{8}|[0-9]{12}|[0-9]{13}|[0-9]{14})"))
            throw new IllegalArgumentException("Expected GTIN-8, UPC-A, EAN-13 or GTIN-14");
        int sum = 0;
        for (int i = value.length() - 2, weight = 3; i >= 0; i--, weight = 4 - weight)
            sum += (value.charAt(i) - '0') * weight;
        if ((10 - sum % 10) % 10 != value.charAt(value.length() - 1) - '0')
            throw new IllegalArgumentException("Invalid barcode check digit");
        return "0".repeat(14 - value.length()) + value;
    }

    record Candidate(String id, String name, String brand, String barcode) {}
}
