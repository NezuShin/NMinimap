package su.nezushin.nminimap.packets.encoding;

import su.nezushin.nminimap.api.MapCanvas;
import su.nezushin.nminimap.util.ColorUtil;

import java.util.List;

/**
 * Fallback encoder that quantizes a {@link MapCanvas} into a single classic vanilla-palette map
 * (1 texel = 1 minimap pixel, up to {@code 126×126}), sending only the used top-left sub-rectangle.
 */
public final class PaletteMapEncoder implements MapEncoder {

    public static final PaletteMapEncoder INSTANCE = new PaletteMapEncoder();

    private PaletteMapEncoder() {
    }

    @Override
    public List<MapPacketData> encode(MapCanvas canvas, boolean isRight, boolean isRound, int uiScale) {
        int w = canvas.getWidth();
        int h = canvas.getHeight();
        int texW = Math.max(6, w + 1);
        int texH = h + 1;
        byte[] data = new byte[texW * texH];

        data[0] = MAGIC_0;
        data[1] = MAGIC_1;
        data[2] = MAGIC_2;
        data[3] = MapEncoder.styleMetaByte(isRight, isRound);
        data[4] = 0; // Explicitly transparent so shader selects classic palette mode
        data[5] = RgbMapEncoder.encode6(uiScale);

        int[] pixels = canvas.getRawPixels();
        for (int y = 0; y < h; y++) {
            int srcRow = y * w;
            int dstRow = (y + 1) * texW + 1;
            for (int x = 0; x < w; x++) {
                int argb = pixels[srcRow + x];
                if (((argb >>> 24) & 0xFF) < 128)
                    continue;
                data[dstRow + x] = ColorUtil.getNearestColor(argb);
            }
        }

        return List.of(new MapPacketData(0, texW, texH, data));
    }
}
