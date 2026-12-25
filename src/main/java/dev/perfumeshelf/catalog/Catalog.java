package dev.perfumeshelf.catalog;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Catalog {
    private final JdbcClient jdbc;

    private final ObjectProvider<CatalogSearchCache> cache;

    Catalog(JdbcClient jdbc, ObjectProvider<CatalogSearchCache> cache) {
        this.jdbc = jdbc;
        this.cache = cache;
    }

    List<Perfume> search(String note, String brand) {
        var normalizedNote = note.strip().toLowerCase(Locale.ROOT);
        var normalizedBrand = brand.strip().toLowerCase(Locale.ROOT);
        var optionalCache = cache.getIfAvailable();
        return optionalCache == null ? query(normalizedNote, normalizedBrand)
            : optionalCache.search(normalizedNote, normalizedBrand, () -> query(normalizedNote, normalizedBrand));
    }

    private List<Perfume> query(String note, String brand) {
        return jdbc.sql("""
            select p.id, p.name, p.brand, p.description,
                   array_agg(n.note order by n.note) as notes
            from perfume p join perfume_note n on n.perfume_id = p.id
            where (:brand = '' or lower(p.brand) = :brand)
                and (:note = '' or exists (
                select 1 from perfume_note f where f.perfume_id = p.id and f.note = :note
            ))
            group by p.id, p.name, p.brand, p.description
            order by p.name, p.id
            """).param("note", note)
            .param("brand", brand)
            .query((rs, row) -> new Perfume(
                rs.getString("id"), rs.getString("name"), rs.getString("brand"),
                rs.getString("description"), Arrays.asList((String[]) rs.getArray("notes").getArray())
            )).list();
    }

    record Perfume(String id, String name, String brand, String description, List<String> notes) {}
}
