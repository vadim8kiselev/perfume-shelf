package dev.perfumeshelf.catalog;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Small, explicit demo taxonomy; not a claim about official fragrance classifications. */
public final class NoteFamily {
    private static final Map<String, List<String>> NOTES = Map.of(
        "citrus", List.of("bergamot", "lemon"),
        "floral", List.of("iris", "jasmine", "neroli", "rose", "violet"),
        "woody", List.of("cedar", "patchouli", "sandalwood", "vetiver"),
        "green", List.of("green tea", "mint", "sage"),
        "fruity", List.of("fig", "pear"),
        "spicy", List.of("black pepper", "cardamom"),
        "amber", List.of("amber", "incense", "tonka bean", "vanilla"),
        "fresh", List.of("musk", "sea salt")
    );

    private NoteFamily() {}

    static List<String> notesFor(String rawFamily) {
        var family = rawFamily.strip().toLowerCase(Locale.ROOT);
        if (family.isEmpty()) return List.of();
        var notes = NOTES.get(family);
        if (notes == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown note family");
        return notes;
    }

    public static String classify(String note) {
        return NOTES.entrySet().stream()
            .filter(entry -> entry.getValue().contains(note))
            .map(Map.Entry::getKey).findFirst().orElse("other");
    }
}
