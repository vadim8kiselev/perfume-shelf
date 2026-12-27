import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Draw a fictional label using plain text; no external photographs. */
class LabelImageFixture {
    public static void main(String[] args) throws Exception {
        var image = new BufferedImage(850, 320, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 850, 320);
        g.setColor(Color.BLACK);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        if (!args[0].equals("blank")) {
            g.drawString(args[0].equals("unknown") ? "Unknown Scent" : "CITRUS SWITCH", 50, 145);
            g.setFont(new Font("SansSerif", Font.PLAIN, 36));
            g.drawString("Example Atelier", 50, 220);
        }
        g.dispose();
        ImageIO.write(image, args[1].endsWith(".jpg") ? "jpeg" : "png", Path.of(args[1]).toFile());
    }
}
