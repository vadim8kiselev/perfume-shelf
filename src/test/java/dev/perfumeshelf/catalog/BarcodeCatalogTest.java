package dev.perfumeshelf.catalog;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BarcodeCatalogTest {
    @Test void normalizesSupportedGtinLengths() {
        assertEquals("02000000000015", BarcodeCatalog.normalize(" 2000000000015 "));
        assertEquals("02000000000015", BarcodeCatalog.normalize("02000000000015"));
        assertEquals("00036000291452", BarcodeCatalog.normalize("036000291452"));
        assertEquals("00000096385074", BarcodeCatalog.normalize("96385074"));
    }

    @Test void rejectsWrongLengthCharactersAndChecksum() {
        for (String code : new String[]{"2000000000014", "200 0000000015", "111", "abc", ""})
            assertThrows(IllegalArgumentException.class, () -> BarcodeCatalog.normalize(code));
    }
}
