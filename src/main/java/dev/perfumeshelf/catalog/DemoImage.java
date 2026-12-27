package dev.perfumeshelf.catalog;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

final class DemoImage {
    static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final long MAX_PIXELS = 8_000_000;
    private static final int MAX_SIDE = 4000;

    private DemoImage() {}

    static BufferedImage read(byte[] bytes) {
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
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException invalidImage) {
            throw new IllegalArgumentException("Invalid image", invalidImage);
        }
    }
}
