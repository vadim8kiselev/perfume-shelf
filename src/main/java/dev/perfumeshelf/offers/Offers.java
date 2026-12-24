package dev.perfumeshelf.offers;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Offers {
    private final JdbcClient jdbc;

    Offers(JdbcClient jdbc) { this.jdbc = jdbc; }

    Optional<Offer> find(String perfumeId) {
        return jdbc.sql("""
            select perfume_id, seller, cost_cents, market_cents,
                least(market_cents, cost_cents + cost_cents / 5) as amount_cents,
                'USD' as currency
            from demo_offer where perfume_id = :perfume
            """).param("perfume", perfumeId).query(Offer.class).optional();
    }

    Optional<Quote> quote(UUID owner, String perfumeId) {
        return jdbc.sql("""
            insert into demo_quote(id, owner_id, perfume_id, seller, amount_cents, currency)
            select :id, :owner, perfume_id, seller,
                least(market_cents, cost_cents + cost_cents / 5), 'USD'
            from demo_offer where perfume_id = :perfume
            returning id, perfume_id, seller, amount_cents, currency
            """).param("id", UUID.randomUUID()).param("owner", owner)
            .param("perfume", perfumeId).query(Quote.class).optional();
    }

    record Offer(String perfumeId, String seller, int costCents, int marketCents, int amountCents, String currency) {}

    record Quote(UUID id, String perfumeId, String seller, int amountCents, String currency) {}
}
