package dev.perfumeshelf.offers;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PriceImporter {
    private final JdbcClient jdbc;

    PriceImporter(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Transactional
    public int ingest(List<PriceObservationSource.Observation> observations) {
        var perfumes = observations.stream().map(PriceObservationSource.Observation::perfumeId).distinct().sorted().toList();
        // All imports lock affected fragrances in the same order before updating history or offers.
        for (var id : perfumes) {
            if (jdbc.sql("select id from perfume where id = :id for update").param("id", id)
                .query(String.class).optional().isEmpty())
                throw new IllegalArgumentException("Unknown fragrance: " + id);
        }
        int inserted = 0;
        for (var row : observations) {
            int added = jdbc.sql("""
                insert into demo_price_observation(perfume_id, seller, observed_at, cost_cents, market_cents)
                values (:perfume, :seller, :at, :cost, :market)
                on conflict (perfume_id, seller, observed_at) do nothing
                """).param("perfume", row.perfumeId()).param("seller", row.seller()).param("at", row.observedAt())
                .param("cost", row.costCents()).param("market", row.marketCents()).update();
            if (added == 0 && !jdbc.sql("""
                select exists(select 1 from demo_price_observation where perfume_id = :perfume
                    and seller = :seller and observed_at = :at and cost_cents = :cost and market_cents = :market)
                """).param("perfume", row.perfumeId()).param("seller", row.seller()).param("at", row.observedAt())
                .param("cost", row.costCents()).param("market", row.marketCents()).query(Boolean.class).single())
                throw new IllegalStateException("Conflicting price observation");
            inserted += added;
        }
        for (var id : perfumes) {
            // Use each seller's newest observation, not a historical minimum. Pick the lowest quoted price.
            jdbc.sql("""
                with latest as (
                    select distinct on (seller) seller, cost_cents, market_cents
                    from demo_price_observation where perfume_id = :id
                    order by seller, observed_at desc
                )
                insert into demo_offer(perfume_id, seller, cost_cents, market_cents)
                select :id, seller, cost_cents, market_cents from latest
                order by least(market_cents, cost_cents + cost_cents / 5), cost_cents, seller
                limit 1
                on conflict (perfume_id) do update set seller = excluded.seller,
                    cost_cents = excluded.cost_cents, market_cents = excluded.market_cents
                """).param("id", id).update();
        }
        return inserted;
    }
}
