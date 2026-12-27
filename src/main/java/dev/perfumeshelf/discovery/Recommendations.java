package dev.perfumeshelf.discovery;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Recommendations {
    private final JdbcClient jdbc;

    Recommendations(JdbcClient jdbc) { this.jdbc = jdbc; }

    List<Match> forOwner(UUID owner, boolean different) {
        if (owner == null) return List.of();
        List<Match> matches = jdbc.sql("""
            with preferred as (
                select distinct n.note from shelf_entry s
                join perfume_note n on n.perfume_id = s.perfume_id
                where s.owner_id = :owner
            ), profile as (select count(*) as size from preferred)
            select p.id, p.name, p.brand, profile.size as preferred_count,
                   count(*) as note_count, count(pr.note) as shared_count,
                   coalesce(array_agg(pr.note order by pr.note)
                       filter (where pr.note is not null), array[]::text[]) as shared,
                   coalesce(array_agg(n.note order by n.note)
                       filter (where pr.note is null), array[]::text[]) as novel
            from perfume p
            join perfume_note n on n.perfume_id = p.id
            left join preferred pr on pr.note = n.note
            cross join profile
            where profile.size > 0 and not exists (
                select 1 from shelf_entry s
                where s.owner_id = :owner and s.perfume_id = p.id
            )
            group by p.id, p.name, p.brand, profile.size
            """).param("owner", owner).query((rs, row) -> {
                int shared = rs.getInt("shared_count");
                int union = rs.getInt("preferred_count") + rs.getInt("note_count") - shared;
                return new Match(rs.getString("id"), rs.getString("name"), rs.getString("brand"),
                    shared / (double) union,
                    Arrays.asList((String[]) rs.getArray("shared").getArray()),
                    Arrays.asList((String[]) rs.getArray("novel").getArray()));
            }).list();
        Comparator<Match> order = different
            ? Comparator.comparingDouble(Match::score)
                .thenComparing(Comparator.comparingInt((Match match) -> match.newNotes().size()).reversed())
            : Comparator.comparingDouble(Match::score).reversed();
        return matches.stream().sorted(order.thenComparing(Match::id)).toList();
    }

    record Match(String id, String name, String brand, double score,
                 List<String> sharedNotes, List<String> newNotes) {}
}
