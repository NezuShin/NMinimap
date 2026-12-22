package su.nezushin.nminimap.chunks.colors;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * 256×256 Minecraft colormap texture ({@code grass.png}, {@code foliage.png}, {@code dry_foliage.png}).
 */
public final class ColorMap {

    private final int width;
    private final int height;
    private final int[] pixels;

    private ColorMap(int width, int height, int[] pixels) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public static ColorMap fromBytes(byte[] pngBytes, int fallbackRgb) throws IOException {
        if (pngBytes == null || pngBytes.length == 0)
            return solid(fallbackRgb);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(pngBytes));
        if (img == null)
            return solid(fallbackRgb);
        int w = img.getWidth();
        int h = img.getHeight();
        int[] pixels = new int[w * h];
        img.getRGB(0, 0, w, h, pixels, 0, w);
        return new ColorMap(w, h, pixels);
    }

    public static ColorMap solid(int rgb) {
        return new ColorMap(1, 1, new int[]{rgb & 0xFFFFFF});
    }

    /**
     * Vanilla Minecraft colormap lookup: clamps {@code temperature} and {@code downfall} to {@code [0, 1]},
     * scales {@code downfall *= temperature}, and samples {@code ((1 - t) * (w-1), (1 - d) * (h-1))}.
     */
    public int sample(double temperature, double downfall) {
        double t = clamp01(temperature);
        double d = clamp01(downfall) * t;
        int x = (int) ((1.0 - t) * (width - 1));
        int y = (int) ((1.0 - d) * (height - 1));
        return pixels[x + y * width] & 0xFFFFFF;
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
