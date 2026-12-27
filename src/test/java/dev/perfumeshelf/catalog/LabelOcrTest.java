package dev.perfumeshelf.catalog;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class LabelOcrTest {
    @Test void rejectsInvalidImagesBeforeStartingProcess() {
        var reader = new LabelOcr("/nonexistent-test-binary");
        assertThrows(IllegalArgumentException.class, () -> reader.read(new byte[]{1,2,3}));
    }

    @Test void unavailableReaderReturnsServiceUnavailable() throws Exception {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(30, 30, BufferedImage.TYPE_INT_RGB), "png", bytes));
        var reader = new LabelOcr("/nonexistent-test-binary");
        var error = assertThrows(ResponseStatusException.class, () -> reader.read(bytes.toByteArray()));
        assertEquals(503, error.getStatusCode().value());
    }
}
