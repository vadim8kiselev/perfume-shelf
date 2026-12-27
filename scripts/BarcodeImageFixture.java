import com.google.zxing.BarcodeFormat;
import com.google.zxing.oned.EAN13Writer;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Generate a synthetic barcode label (never a real customer image). */
class BarcodeImageFixture {
    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(400, 160, BufferedImage.TYPE_INT_RGB);
        var bars = args[0].equals("blank") ? null : new EAN13Writer().encode(args[0], BarcodeFormat.EAN_13, 400, 160);
        for (int y = 0; y < 160; y++)
            for (int x = 0; x < 400; x++)
                image.setRGB(x, y, bars != null && bars.get(x, y) ? 0 : 0xffffff);
        ImageIO.write(image, args[1].endsWith(".jpg") ? "jpeg" : "png", Path.of(args[1]).toFile());
    }
}
