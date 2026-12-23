package su.nezushin.nminimap.packets.encoding;

import su.nezushin.nminimap.api.MapCanvas;
import su.nezushin.nminimap.util.ColorUtil;

import java.util.List;

/**
 * Encodes a {@link MapCanvas} into full 24-bit RGB using 2×2 map texels per minimap pixel (4 × 6 bits).
 * <p>
 * Each 6-bit chunk ({@code 0..63}) is mapped to an opaque vanilla {@code MapPalette} entry whose RGB satisfies
 * {@code (r * 3 + g + b) & 63 == value}, allowing zero-LUT decoding in the fragment shader.
 * <p>
 * Texel rows {@code 0..1} hold the magic/metadata header ({@code (4, 0)} carries the mode/quadrant index).
 * Canvases up to {@code 64×63} fit in a single map (slot 0); larger canvases up to {@code 126×126} split
 * cleanly into 4 quadrants (slots 0..3).
 */
public final class RgbMapEncoder implements MapEncoder {

    public static final RgbMapEncoder INSTANCE = new RgbMapEncoder();

    private static final byte[] ENCODE_TABLE = new byte[64];

    static {
        boolean[] found = new boolean[64];
        int count = 0;
        for (int i = 4; i < ColorUtil.colors.length && count < 64; i++) {
            var c = ColorUtil.colors[i];
            int v = (c.getRed() * 3 + c.getGreen() + c.getBlue()) & 63;
            if (!found[v]) {
                found[v] = true;
                ENCODE_TABLE[v] = (byte) i;
                count++;
            }
        }
        if (count != 64) {
            throw new IllegalStateException("Expected 64 unique RGB encoding palette values, found " + count);
        }
    }

    private RgbMapEncoder() {
    }

    /** Encodes a 6-bit integer ({@code 0..63}) to its corresponding opaque vanilla map palette byte. */
    public static byte encode6(int value6) {
        return ENCODE_TABLE[value6 & 63];
    }

    @Override
    public List<MapPacketData> encode(MapCanvas canvas, boolean isRight, boolean isRound, int uiScale) {
        int w = canvas.getWidth();
        int h = canvas.getHeight();
        int[] pixels = canvas.getRawPixels();
        byte styleMeta = MapEncoder.styleMetaByte(isRight, isRound);

        if (w <= 64 && h <= 63) {
            return List.of(encodeRegion(0, 0, styleMeta, uiScale, pixels, w, 0, 0, w, h));
        }

        int splitX = (w + 1) / 2;
        int splitY = (h + 1) / 2;
        return List.of(
                encodeRegion(0, 1, styleMeta, uiScale, pixels, w, 0, 0, splitX, splitY),
                encodeRegion(1, 2, styleMeta, uiScale, pixels, w, splitX, 0, w - splitX, splitY),
                encodeRegion(2, 3, styleMeta, uiScale, pixels, w, 0, splitY, splitX, h - splitY),
                encodeRegion(3, 4, styleMeta, uiScale, pixels, w, splitX, splitY, w - splitX, h - splitY)
        );
    }

    private static MapPacketData encodeRegion(int slot, int rgbMeta, byte styleMeta, int uiScale,
                                              int[] pixels, int canvasWidth,
                                              int x0, int y0, int rw, int rh) {
        int texW = Math.max(6, rw * 2);
        int texH = (rh + 1) * 2;
        byte[] data = new byte[texW * texH];

        data[0] = MAGIC_0;
        data[1] = MAGIC_1;
        data[2] = MAGIC_2;
        data[3] = styleMeta;
        data[4] = ENCODE_TABLE[rgbMeta & 63];
        data[5] = ENCODE_TABLE[uiScale & 63];

        for (int ly = 0; ly < rh; ly++) {
            int srcRow = (y0 + ly) * canvasWidth + x0;
            int dstRow0 = ((ly + 1) * 2) * texW;
            int dstRow1 = dstRow0 + texW;
            for (int lx = 0; lx < rw; lx++) {
                int argb = pixels[srcRow + lx];
                if (((argb >>> 24) & 0xFF) < 128)
                    continue;
                int tx = lx * 2;
                data[dstRow0 + tx] = ENCODE_TABLE[(argb >> 18) & 63];
                data[dstRow0 + tx + 1] = ENCODE_TABLE[(argb >> 12) & 63];
                data[dstRow1 + tx] = ENCODE_TABLE[(argb >> 6) & 63];
                data[dstRow1 + tx + 1] = ENCODE_TABLE[argb & 63];
            }
        }

        return new MapPacketData(slot, texW, texH, data);
    }
}
