package dev.perfumeshelf.collection;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShelfProfileTest {
    @Test void countsDistinctFragrancesForEveryFamilyAndNote() {
        var profile = ShelfProfile.from(List.of(
            new ShelfProfile.Row("p1", "Brand", "amber"),
            new ShelfProfile.Row("p1", "Brand", "vanilla"),
            new ShelfProfile.Row("p1", "Brand", "vanilla"),
            new ShelfProfile.Row("p2", "Brand", "vanilla"),
            new ShelfProfile.Row("p2", "Brand", "cedar"),
            new ShelfProfile.Row("p3", "Other", "unknown"),
            new ShelfProfile.Row("p4", "Other", null)
        ));
        assertEquals(4, profile.fragrances());
        assertEquals(List.of(new ShelfProfile.Count("Brand", 2), new ShelfProfile.Count("Other", 2)), profile.brands());
        assertEquals(List.of(new ShelfProfile.Count("amber", 2),
            new ShelfProfile.Count("other", 1), new ShelfProfile.Count("woody", 1)), profile.families());
        assertEquals(new ShelfProfile.Count("vanilla", 2), profile.notes().getFirst());
    }

    @Test void emptyCollectionHasNoProfile() {
        assertEquals(new ShelfProfile(0, List.of(), List.of(), List.of()), ShelfProfile.from(List.of()));
    }
}
