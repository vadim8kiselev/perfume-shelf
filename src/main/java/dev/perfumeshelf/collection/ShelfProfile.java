package dev.perfumeshelf.collection;

import dev.perfumeshelf.catalog.NoteFamily;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

record ShelfProfile(long fragrances, List<Count> brands, List<Count> notes, List<Count> families) {
    record Count(String value, long count) {}
    record Row(String perfumeId, String brand, String note) {}

    static ShelfProfile from(List<Row> rows) {
        Set<String> fragrances = new HashSet<>();
        Map<String, Set<String>> brands = new HashMap<>();
        Map<String, Set<String>> notes = new HashMap<>();
        Map<String, Set<String>> families = new HashMap<>();
        for (var row : rows) {
            fragrances.add(row.perfumeId());
            add(brands, row.brand(), row.perfumeId());
            if (row.note() != null) {
                add(notes, row.note(), row.perfumeId());
                add(families, NoteFamily.classify(row.note()), row.perfumeId());
            }
        }
        return new ShelfProfile(fragrances.size(), counts(brands), counts(notes), counts(families));
    }

    private static void add(Map<String, Set<String>> counts, String value, String perfumeId) {
        counts.computeIfAbsent(value, key -> new HashSet<>()).add(perfumeId);
    }

    private static List<Count> counts(Map<String, Set<String>> values) {
        return values.entrySet().stream().map(entry -> new Count(entry.getKey(), entry.getValue().size()))
            .sorted(Comparator.comparingLong(Count::count).reversed().thenComparing(Count::value))
            .toList();
    }
}
