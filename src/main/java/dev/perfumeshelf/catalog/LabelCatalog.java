package dev.perfumeshelf.catalog;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class LabelCatalog {
    static final int MAX_TEXT = 512;
    private final JdbcClient jdbc;
    LabelCatalog(JdbcClient jdbc) { this.jdbc = jdbc; }

    List<Candidate> find(String text) {
        if (text == null || text.isBlank() || text.length() > MAX_TEXT)
            throw new IllegalArgumentException("Provide up to 512 characters of label text");
        // Compare complete normalized name phrases, not arbitrary substrings or brand-only guesses.
        return jdbc.sql("""
            with label as (
                select ' ' || trim(regexp_replace(lower(:text), '[^[:alnum:]]+', ' ', 'g')) || ' ' as words
            ), normalized as (
                select id, name, brand,
                    trim(regexp_replace(lower(name), '[^[:alnum:]]+', ' ', 'g')) as name_key,
                    trim(regexp_replace(lower(brand), '[^[:alnum:]]+', ' ', 'g')) as brand_key
                from perfume
            )
            select id, name, brand,
                (brand_key <> '' and strpos(label.words, ' ' || brand_key || ' ') > 0) as brand_matched
            from normalized cross join label
            where name_key <> '' and strpos(label.words, ' ' || name_key || ' ') > 0
            order by brand_matched desc, name, id
            limit 5
            """).param("text", text).query(Candidate.class).list();
    }

    record Candidate(String id, String name, String brand, boolean brandMatched) {}
}
