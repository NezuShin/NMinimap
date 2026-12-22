package su.nezushin.nminimap.api;

import org.bukkit.Color;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;

/**
 * Mutable ARGB pixel buffer ({@code 0xAARRGGBB}) representing the visible minimap surface.
 * <p>
 * Coordinates are 0-based ({@code 0 .. width-1}, {@code 0 .. height-1}) with no reserved header rows or
 * quadrant math exposed. Pixels with alpha {@code < 128} are encoded as transparent; opaque pixels carry full
 * 24-bit RGB.
 * <p>
 * For shape/image drawing, {@link #getImage()} and {@link #getGraphics()} lazily wrap the same backing
 * {@code int[]} with zero copying. Any lazily created {@link Graphics2D} is disposed automatically after
 * {@link su.nezushin.nminimap.api.events.AsyncMapRenderEvent}.
 */
public final class MapCanvas {

    private static final int[] BAND_MASKS = {0x00FF0000, 0x0000FF00, 0x000000FF, 0xFF000000};

    private final int width;
    private final int height;
    private final int[] pixels;

    private BufferedImage image;
    private Graphics2D graphics;

    public MapCanvas(int width, int height) {
        if (width <= 0 || height <= 0)
            throw new IllegalArgumentException("Canvas dimensions must be positive: " + width + "x" + height);
        this.width = width;
        this.height = height;
        this.pixels = new int[width * height];
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getCenterX() {
        return width / 2;
    }

    public int getCenterY() {
        return height / 2;
    }

    public boolean inBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    /** Returns the packed {@code 0xAARRGGBB} pixel at {@code (x, y)}, or {@code 0} if out of bounds. */
    public int getRgb(int x, int y) {
        if (!inBounds(x, y))
            return 0;
        return pixels[x + y * width];
    }

    /** Sets an opaque 24-bit RGB pixel ({@code 0xFF000000 | rgb}). */
    public void setRgb(int x, int y, int rgb) {
        if (!inBounds(x, y))
            return;
        pixels[x + y * width] = 0xFF000000 | (rgb & 0xFFFFFF);
    }

    /** Sets an opaque RGB pixel from 0..255 channel values. */
    public void setRgb(int x, int y, int r, int g, int b) {
        setRgb(x, y, ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF));
    }

    /** Sets a packed {@code 0xAARRGGBB} pixel directly ({@code 0} = transparent). */
    public void setArgb(int x, int y, int argb) {
        if (!inBounds(x, y))
            return;
        pixels[x + y * width] = argb;
    }

    /** Alpha-blends a packed {@code 0xAARRGGBB} color over the existing pixel using SrcOver. */
    public void blendArgb(int x, int y, int argb) {
        if (!inBounds(x, y))
            return;
        int sa = (argb >>> 24) & 0xFF;
        if (sa == 0)
            return;
        int idx = x + y * width;
        if (sa == 255) {
            pixels[idx] = argb;
            return;
        }
        int dst = pixels[idx];
        int da = (dst >>> 24) & 0xFF;
        if (da == 0) {
            pixels[idx] = argb;
            return;
        }
        int invSa = 255 - sa;
        int outA = sa + (da * invSa + 127) / 255;
        int sr = (argb >> 16) & 0xFF, sg = (argb >> 8) & 0xFF, sb = argb & 0xFF;
        int dr = (dst >> 16) & 0xFF, dg = (dst >> 8) & 0xFF, db = dst & 0xFF;
        int r = (sr * sa + dr * invSa + 127) / 255;
        int g = (sg * sa + dg * invSa + 127) / 255;
        int b = (sb * sa + db * invSa + 127) / 255;
        pixels[idx] = (outA << 24) | (r << 16) | (g << 8) | b;
    }

    /** Clears a pixel to transparent ({@code 0}). */
    public void clear(int x, int y) {
        if (!inBounds(x, y))
            return;
        pixels[x + y * width] = 0;
    }

    /** Returns the pixel at {@code (x, y)} as a Bukkit {@link Color}, or {@code null} if transparent/out of bounds. */
    public Color getColor(int x, int y) {
        int argb = getRgb(x, y);
        if ((argb >>> 24) == 0)
            return null;
        return Color.fromARGB(argb);
    }

    /** Sets the pixel at {@code (x, y)} from a Bukkit {@link Color} ({@code null} clears to transparent). */
    public void setColor(int x, int y, Color color) {
        if (color == null) {
            clear(x, y);
            return;
        }
        setArgb(x, y, color.asARGB());
    }

    /** Fills a rectangle clipped to the canvas bounds, alpha-blending if {@code argb} is semi-transparent. */
    public void fillRect(int x, int y, int w, int h, int argb) {
        if (w <= 0 || h <= 0)
            return;
        int x0 = Math.max(0, x);
        int y0 = Math.max(0, y);
        int x1 = Math.min(width, x + w);
        int y1 = Math.min(height, y + h);
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 255 || alpha == 0) {
            for (int py = y0; py < y1; py++) {
                int row = py * width;
                for (int px = x0; px < x1; px++) {
                    pixels[row + px] = argb;
                }
            }
        } else {
            for (int py = y0; py < y1; py++) {
                for (int px = x0; px < x1; px++) {
                    blendArgb(px, py, argb);
                }
            }
        }
    }

    /** Direct access to the backing {@code int[width * height]} {@code 0xAARRGGBB} array. */
    public int[] getRawPixels() {
        return pixels;
    }

    /**
     * Lazily returns a {@link BufferedImage} ({@code TYPE_INT_ARGB}) sharing this canvas's backing {@code int[]}.
     */
    public BufferedImage getImage() {
        if (image == null) {
            DataBufferInt buffer = new DataBufferInt(pixels, pixels.length);
            WritableRaster raster = Raster.createPackedRaster(buffer, width, height, width, BAND_MASKS, null);
            image = new BufferedImage(ColorModel.getRGBdefault(), raster, false, null);
        }
        return image;
    }

    /**
     * Lazily returns a {@link Graphics2D} drawing directly onto this canvas. Disposed automatically after the render
     * event finishes.
     */
    public Graphics2D getGraphics() {
        if (graphics == null) {
            graphics = getImage().createGraphics();
        }
        return graphics;
    }

    /** Disposes the lazily created {@link Graphics2D} if any. */
    public void disposeGraphics() {
        if (graphics != null) {
            graphics.dispose();
            graphics = null;
        }
    }
}
