package dev.perfumeshelf.offers;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class Offers {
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

    List<PriceObservation> history(String perfumeId, int limit) {
        return jdbc.sql("""
            select seller, observed_at, cost_cents, market_cents, 'USD' as currency
            from demo_price_observation where perfume_id = :perfume
            order by observed_at desc, seller
            limit :limit
            """).param("perfume", perfumeId).param("limit", limit).query(PriceObservation.class).list();
    }

    public Optional<Quote> quote(UUID owner, String perfumeId) {
        return jdbc.sql("""
            insert into demo_quote(id, owner_id, perfume_id, seller, amount_cents, currency)
            select :id, :owner, perfume_id, seller,
                least(market_cents, cost_cents + cost_cents / 5), 'USD'
            from demo_offer where perfume_id = :perfume
            returning id, perfume_id, seller, amount_cents, currency
            """).param("id", UUID.randomUUID()).param("owner", owner)
            .param("perfume", perfumeId).query(Quote.class).optional();
    }

    record PriceObservation(String seller, OffsetDateTime observedAt, int costCents, int marketCents, String currency) {}
    record Offer(String perfumeId, String seller, int costCents, int marketCents, int amountCents, String currency) {}

    public record Quote(UUID id, String perfumeId, String seller, int amountCents, String currency) {}
}
