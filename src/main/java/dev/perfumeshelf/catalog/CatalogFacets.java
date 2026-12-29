package dev.perfumeshelf.catalog;

import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class CatalogFacets {
    private final JdbcClient jdbc;
    CatalogFacets(JdbcClient jdbc) { this.jdbc = jdbc; }

    Facets find(String note, String brand, List<String> familyNotes) {
        // Each dimension counts matches for the opposite filter, so alternatives remain discoverable.
        var rows = jdbc.sql("""
            with eligible as (
                select p.id, p.brand from perfume p
                where (:allFamilies or exists (
                    select 1 from perfume_note f
                    where f.perfume_id = p.id and f.note = any(:familyNotes)
                ))
            ), notes as (
                select n.note as value, count(distinct n.perfume_id) as matches
                from perfume_note n join eligible p on p.id = n.perfume_id
                where (:brand = '' or lower(p.brand) = :brand)
                group by n.note order by matches desc, value limit 100
            ), brands as (
                select p.brand as value, count(distinct p.id) as matches
                from eligible p join perfume_note n on n.perfume_id = p.id
                where (:note = '' or n.note = :note)
                group by p.brand order by matches desc, value limit 100
            )
            select 'note' as kind, value, matches from notes
            union all select 'brand' as kind, value, matches from brands
            order by kind, matches desc, value
            """).param("note", note.strip().toLowerCase(Locale.ROOT))
            .param("brand", brand.strip().toLowerCase(Locale.ROOT))
            .param("allFamilies", familyNotes.isEmpty())
            .param("familyNotes", familyNotes.toArray(String[]::new)).query(Row.class).list();
        return new Facets(rows.stream().filter(row -> row.kind().equals("note")).map(Row::facet).toList(),
            rows.stream().filter(row -> row.kind().equals("brand")).map(Row::facet).toList());
    }

    record Facet(String value, long count) {}
    record Facets(List<Facet> notes, List<Facet> brands) {}
    private record Row(String kind, String value, long matches) {
        Facet facet() { return new Facet(value, matches); }
    }
}
