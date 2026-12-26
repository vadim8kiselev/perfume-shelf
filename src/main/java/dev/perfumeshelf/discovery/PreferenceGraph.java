package dev.perfumeshelf.discovery;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PreferenceGraph {
    private static final int LIMIT_PER_GROUP = 12;
    private final JdbcClient jdbc;

    PreferenceGraph(JdbcClient jdbc) { this.jdbc = jdbc; }

    Graph forOwner(UUID owner) {
        if (owner == null) return new Graph(List.of(), List.of());
        var nodes = jdbc.sql("""
            with owned as (
                select p.id, p.name, p.brand from shelf_entry s
                join perfume p on p.id = s.perfume_id
                where s.owner_id = :owner
                order by p.name, p.id limit :limit
            ), preferred as (
                select distinct n.note from owned o join perfume_note n on n.perfume_id = o.id
            ), candidates as (
                select p.id, p.name, p.brand from perfume p
                left join perfume_note n on n.perfume_id = p.id
                left join preferred pr on pr.note = n.note
                where exists (select 1 from owned)
                  and not exists (select 1 from shelf_entry s where s.owner_id = :owner and s.perfume_id = p.id)
                group by p.id, p.name, p.brand
                order by count(pr.note) desc, p.name, p.id limit :limit
            ), chosen as (
                select *, true as owned from owned
                union all
                select *, false as owned from candidates
            )
            select c.id, c.name, c.brand, c.owned,
                coalesce(array_agg(n.note order by n.note) filter (where n.note is not null),
                         array[]::text[]) as notes
            from chosen c left join perfume_note n on n.perfume_id = c.id
            group by c.id, c.name, c.brand, c.owned
            order by c.owned desc, c.name, c.id
            """).param("owner", owner).param("limit", LIMIT_PER_GROUP)
            .query((rs, row) -> new Node(rs.getString("id"), rs.getString("name"), rs.getString("brand"),
                rs.getBoolean("owned"), Arrays.asList((String[]) rs.getArray("notes").getArray()))).list();
        var links = new ArrayList<Link>();
        for (int i = 0; i < nodes.size(); i++) {
            for (int j = i + 1; j < nodes.size(); j++) {
                var a = nodes.get(i);
                var b = nodes.get(j);
                var union = new HashSet<>(a.notes());
                union.addAll(b.notes());
                var shared = a.notes().stream().filter(b.notes()::contains).toList();
                double similarity = union.isEmpty() ? 0 : shared.size() / (double) union.size();
                links.add(new Link(a.id(), b.id(), similarity, shared, a.brand().equalsIgnoreCase(b.brand())));
            }
        }
        return new Graph(nodes, List.copyOf(links));
    }

    record Graph(List<Node> nodes, List<Link> links) {}
    record Node(String id, String name, String brand, boolean owned, List<String> notes) {}
    record Link(String source, String target, double similarity, List<String> sharedNotes, boolean sameBrand) {}
}
