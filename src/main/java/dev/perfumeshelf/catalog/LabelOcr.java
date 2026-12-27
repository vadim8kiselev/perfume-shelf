package dev.perfumeshelf.catalog;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class LabelOcr {
    private static final int MAX_SIDE = 1600;
    private static final int MAX_OUTPUT = 4096;
    private final Semaphore slots = new Semaphore(2);
    private final String executable;

    LabelOcr(@Value("${shelf.ocr.command:tesseract}") String executable) {
        this.executable = executable;
    }

    String read(byte[] imageBytes) {
        if (!slots.tryAcquire())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Label reader is busy");
        try {
            return recognize(png(DemoImage.read(imageBytes)));
        } finally {
            slots.release();
        }
    }

    private String recognize(byte[] input) {
        final Process process;
        try {
            // Fixed argument vector, no shell; stdin/stdout only, no files or external API.
            var builder = new ProcessBuilder(executable, "stdin", "stdout", "-l", "eng", "--psm", "6")
                .redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().put("OMP_THREAD_LIMIT", "1");
            process = builder.start();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Local label reader unavailable");
        }
        try (var io = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                Future<?> writer = io.submit(() -> {
                    try (var stdin = process.getOutputStream()) { stdin.write(input); }
                    return null;
                });
                Future<byte[]> reader = io.submit(() -> {
                    try (var stdout = process.getInputStream()) { return stdout.readNBytes(MAX_OUTPUT + 1); }
                });
                if (!process.waitFor(3, TimeUnit.SECONDS))
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Label reader timed out");
                if (process.exitValue() != 0)
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Local label reader failed");
                writer.get(100, TimeUnit.MILLISECONDS);
                var output = reader.get(100, TimeUnit.MILLISECONDS);
                if (output.length > MAX_OUTPUT) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Label text too long");
                String text = new String(output, StandardCharsets.UTF_8).strip();
                if (text.length() > LabelCatalog.MAX_TEXT)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Label text too long");
                return text;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Label reader interrupted");
            } catch (ExecutionException | TimeoutException failure) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Local label reader failed");
            } finally {
                if (process.isAlive()) process.destroyForcibly();
            }
        }
    }

    private static byte[] png(BufferedImage image) {
        double scale = Math.min(1.0, MAX_SIDE / (double) Math.max(image.getWidth(), image.getHeight()));
        int width = Math.max(1, (int)Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int)Math.round(image.getHeight() * scale));
        var clean = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = clean.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        try (var bytes = new ByteArrayOutputStream(); var output = new MemoryCacheImageOutputStream(bytes)) {
            if (!ImageIO.write(clean, "png", output)) throw new IOException("PNG writer unavailable");
            output.flush();
            return bytes.toByteArray();
        } catch (IOException error) {
            throw new IllegalArgumentException("Could not prepare the image");
        }
    }
}
