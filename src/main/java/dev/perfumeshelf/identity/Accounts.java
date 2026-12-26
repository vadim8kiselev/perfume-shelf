package dev.perfumeshelf.identity;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class Accounts {
    private final JdbcClient jdbc;

    Accounts(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    public UUID resolve(String issuer, String subject) {
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank())
            throw new IllegalArgumentException("OIDC issuer and subject are required");
        var existing = jdbc.sql("select id from shelf_account where issuer=:issuer and subject=:subject")
            .param("issuer", issuer).param("subject", subject).query(UUID.class).optional();
        if (existing.isPresent()) return existing.get();
        var created = jdbc.sql("""
            insert into shelf_account(id, issuer, subject) values (:id,:issuer,:subject)
            on conflict (issuer,subject) do nothing returning id
            """).param("id", UUID.randomUUID()).param("issuer", issuer).param("subject", subject)
            .query(UUID.class).optional();
        return created.orElseGet(() -> jdbc.sql("""
            select id from shelf_account where issuer=:issuer and subject=:subject
            """).param("issuer", issuer).param("subject", subject).query(UUID.class).single());
    }
}
