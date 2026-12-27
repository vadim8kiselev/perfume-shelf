package dev.perfumeshelf.catalog;

import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class BarcodeImage {
    static final int MAX_BYTES = DemoImage.MAX_BYTES;
    private BarcodeImage() {}

    static Optional<String> decode(byte[] bytes) {
        var image = DemoImage.read(bytes);
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        var source = new RGBLuminanceSource(width, height, pixels);
        var bitmap = new BinaryBitmap(new HybridBinarizer(source));
        var hints = Map.of(DecodeHintType.POSSIBLE_FORMATS,
            List.of(BarcodeFormat.EAN_8, BarcodeFormat.EAN_13, BarcodeFormat.UPC_A, BarcodeFormat.ITF),
            DecodeHintType.TRY_HARDER, Boolean.TRUE);
        try {
            return Optional.of(BarcodeCatalog.normalize(new MultiFormatReader().decode(bitmap, hints).getText()));
        } catch (NotFoundException | IllegalArgumentException notFound) {
            return Optional.empty();
        }
    }
}
