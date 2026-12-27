package dev.perfumeshelf.catalog;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class BarcodeImage {
    static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final long MAX_PIXELS = 8_000_000;
    private static final int MAX_SIDE = 4000;

    private BarcodeImage() {}

    static Optional<String> decode(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_BYTES)
            throw new IllegalArgumentException("Image must be between 1 byte and 2 MiB");
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("Unsupported image");
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!"png".equalsIgnoreCase(format) && !"jpeg".equalsIgnoreCase(format)
                    && !"jpg".equalsIgnoreCase(format))
                    throw new IllegalArgumentException("Only PNG and JPEG images are supported");
                reader.setInput(input, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE
                    || (long) width * height > MAX_PIXELS)
                    throw new IllegalArgumentException("Image dimensions exceed the demo limit");
                var image = reader.read(0);
                int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
                var source = new RGBLuminanceSource(width, height, pixels);
                var bitmap = new BinaryBitmap(new HybridBinarizer(source));
                var hints = Map.of(DecodeHintType.POSSIBLE_FORMATS,
                    List.of(BarcodeFormat.EAN_8, BarcodeFormat.EAN_13, BarcodeFormat.UPC_A, BarcodeFormat.ITF),
                    DecodeHintType.TRY_HARDER, Boolean.TRUE);
                try {
                    return Optional.of(BarcodeCatalog.normalize(new MultiFormatReader().decode(bitmap, hints).getText()));
                } catch (NotFoundException notFound) {
                    return Optional.empty();
                } catch (IllegalArgumentException invalidGtin) {
                    return Optional.empty();
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException invalidImage) {
            throw new IllegalArgumentException("Invalid image", invalidImage);
        }
    }
}
