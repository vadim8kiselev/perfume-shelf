package dev.perfumeshelf.catalog;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Catalog {
    private final JdbcClient jdbc;

    Catalog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Perfume> search(String note, String brand) {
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
            """).param("note", note.strip().toLowerCase(Locale.ROOT))
            .param("brand", brand.strip().toLowerCase(Locale.ROOT))
            .query((rs, row) -> new Perfume(
                rs.getString("id"), rs.getString("name"), rs.getString("brand"),
                rs.getString("description"), Arrays.asList((String[]) rs.getArray("notes").getArray())
            )).list();
    }

    record Perfume(String id, String name, String brand, String description, List<String> notes) {}
}
