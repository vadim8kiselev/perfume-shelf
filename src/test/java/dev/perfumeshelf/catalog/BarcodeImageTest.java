package dev.perfumeshelf.catalog;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.oned.EAN13Writer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BarcodeImageTest {
    @Test void decodesGeneratedLabelsWithoutExternalService() throws Exception {
        var label = new BufferedImage(400, 160, BufferedImage.TYPE_INT_RGB);
        var bars = new EAN13Writer().encode("2000000000015", BarcodeFormat.EAN_13, 400, 160);
        for (int y = 0; y < 160; y++)
            for (int x = 0; x < 400; x++)
                label.setRGB(x, y, bars.get(x, y) ? 0 : 0xffffff);
        assertEquals("02000000000015", BarcodeImage.decode(encode(label, "png")).orElseThrow());
        assertEquals("02000000000015", BarcodeImage.decode(encode(label, "jpeg")).orElseThrow());
    }

    @Test void rejectsUnsupportedOversizedAndInvalidImages() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> BarcodeImage.decode(new byte[]{1, 2, 3}));
        assertThrows(IllegalArgumentException.class, () -> BarcodeImage.decode(new byte[BarcodeImage.MAX_BYTES + 1]));
        var tall = encode(new BufferedImage(1, 4001, BufferedImage.TYPE_BYTE_GRAY), "png");
        assertThrows(IllegalArgumentException.class, () -> BarcodeImage.decode(tall));
        assertTrue(BarcodeImage.decode(encode(new BufferedImage(160, 160, BufferedImage.TYPE_BYTE_GRAY), "png")).isEmpty());
    }

    private static byte[] encode(BufferedImage image, String format) throws Exception {
        try (var out = new ByteArrayOutputStream()) {
            assertTrue(ImageIO.write(image, format, out));
            return out.toByteArray();
        }
    }
}
