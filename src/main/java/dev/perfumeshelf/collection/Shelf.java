package dev.perfumeshelf.collection;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Shelf {
    private final JdbcClient jdbc;

    Shelf(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Entry> find(UUID owner) {
        return jdbc.sql("""
            select p.id, p.name, p.brand
            from shelf_entry s join perfume p on p.id = s.perfume_id
            where s.owner_id = :owner
            order by p.name, p.id
            """).param("owner", owner).query(Entry.class).list();
    }

    ShelfProfile profile(UUID owner) {
        var rows = jdbc.sql("""
            select p.id as perfume_id, p.brand, n.note
            from shelf_entry s join perfume p on p.id = s.perfume_id
            left join perfume_note n on n.perfume_id = p.id
            where s.owner_id = :owner
            """).param("owner", owner).query(ShelfProfile.Row.class).list();
        return ShelfProfile.from(rows);
    }

    boolean add(UUID owner, String perfumeId) {
        return jdbc.sql("""
            with selected as (select id from perfume where id = :id),
            added as (
                insert into shelf_entry(owner_id, perfume_id)
                select :owner, id from selected on conflict do nothing
            )
            select exists(select 1 from selected)
            """).param("owner", owner).param("id", perfumeId).query(Boolean.class).single();
    }

    void remove(UUID owner, String perfumeId) {
        jdbc.sql("delete from shelf_entry where owner_id = :owner and perfume_id = :id")
            .param("owner", owner).param("id", perfumeId).update();
    }

    record Entry(String id, String name, String brand) {}
}
