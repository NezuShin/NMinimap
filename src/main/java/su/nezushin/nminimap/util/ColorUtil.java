package su.nezushin.nminimap.util;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.map.MapPalette;
import org.jetbrains.annotations.NotNull;
import su.nezushin.nminimap.chunks.LayerData;
import su.nezushin.nminimap.util.config.WaterRenderingSettings;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;


public class ColorUtil {

    /** Palette indices are {@code base * 4 + shade}. */
    public static final int SHADE_LOW = 0, SHADE_NORMAL = 1, SHADE_HIGH = 2, SHADE_LOWEST = 3;

    private static final int WATER_BASE = 12;

    /** From this darken factor on, a darkened color may leave its hue to get dark enough. */
    private static final float DARKEN_KEEP_HUE_LIMIT = 0.75f;

    private static final Map<Integer, Byte> colorMap;

    private static final Map<Color, Byte> colorDistanceCache = new ConcurrentHashMap<>();
    private static final Map<Integer, Byte> rgbDistanceCache = new ConcurrentHashMap<>();
    /** Darkened palette per darken factor, keyed by the factor's float bits. */
    private static final Map<Integer, byte[]> darkenTables = new ConcurrentHashMap<>();


    public static byte exactColor(@NotNull Color color) {
        return colorMap.get(color.asRGB());
    }

    /**
     * Clear getNearestColor's cache
     */
    public static void clearColorCache(){
        colorDistanceCache.clear();
        rgbDistanceCache.clear();
        darkenTables.clear();
    }

    /** Converts a vanilla map palette byte to 24-bit RGB ({@code 0x00RRGGBB}), or {@code 0} if transparent. */
    public static int paletteByteToRgb(byte paletteByte) {
        int index = paletteByte & 0xFF;
        if (index < 4 || index >= colors.length)
            return 0;
        return colors[index].asRGB();
    }

    /** Multiplies each channel of a 24-bit RGB color by {@code multiplier / 255}. */
    public static int shadeRgb(int rgb24, int multiplier) {
        if (multiplier >= 255)
            return rgb24 & 0xFFFFFF;
        int r = (((rgb24 >> 16) & 0xFF) * multiplier) / 255;
        int g = (((rgb24 >> 8) & 0xFF) * multiplier) / 255;
        int b = ((rgb24 & 0xFF) * multiplier) / 255;
        return (r << 16) | (g << 8) | b;
    }

    /** Vanilla water depth shading in RGB; tagged {@link LayerData#ALPHA_PRESHADED} so hillshade skips it. */
    public static int waterShadeRgb(int rgb24, int waterDepth, int parity) {
        double diff = waterDepth * 0.1 + parity * 0.2;
        int mult;
        if (diff < 0.5)
            mult = 255;
        else if (diff > 0.9)
            mult = 180;
        else
            mult = 220;
        return LayerData.ALPHA_PRESHADED | shadeRgb(rgb24, mult);
    }

    /** Linearly blends two 24-bit RGB colors: {@code (1 - alpha) * base + alpha * overlay}. */
    public static int blendRgb(int baseRgb24, int overlayRgb24, float alpha) {
        if (alpha <= 0f)
            return baseRgb24 & 0xFFFFFF;
        if (alpha >= 1f)
            return overlayRgb24 & 0xFFFFFF;
        float inv = 1f - alpha;
        int r = Math.min(255, Math.max(0, Math.round(((baseRgb24 >> 16) & 0xFF) * inv + ((overlayRgb24 >> 16) & 0xFF) * alpha)));
        int g = Math.min(255, Math.max(0, Math.round(((baseRgb24 >> 8) & 0xFF) * inv + ((overlayRgb24 >> 8) & 0xFF) * alpha)));
        int b = Math.min(255, Math.max(0, Math.round((baseRgb24 & 0xFF) * inv + (overlayRgb24 & 0xFF) * alpha)));
        return (r << 16) | (g << 8) | b;
    }

    /** Depth-based translucent water in RGB (with optional vanilla checkerboard depth shading); tagged {@link LayerData#ALPHA_PRESHADED}. */
    public static int waterDepthRgb(int bottomRgb24, int waterRgb24, int waterDepth, int parity,
                                    WaterRenderingSettings settings) {
        float progress = settings.depthProgress(waterDepth);
        float alpha = settings.minOpacity() + (settings.maxOpacity() - settings.minOpacity()) * progress;
        int blended = blendRgb(bottomRgb24, waterRgb24, alpha);
        int shaded = settings.checkerboard()
                ? waterShadeRgb(blended, waterDepth, parity)
                : (LayerData.ALPHA_PRESHADED | blended);
        float darken = settings.underwaterDarken() * progress;
        return darken > 0f ? darkenRgb(shaded, darken) : shaded;
    }

    /**
     * Vanilla hillshade in RGB against the Y drawn north of it ({@link LayerData#NO_LAYER} north = flat).
     * Pre-shaded colors ({@link LayerData#ALPHA_PRESHADED}) and {@code NO_LAYER} draw Ys are returned opaque as-is.
     */
    public static int hillshadeRgb(int argb, int y, int northY, int scale, int parity) {
        if (argb == 0)
            return 0;
        if (y == LayerData.NO_LAYER || (argb & 0xFF000000) == LayerData.ALPHA_PRESHADED)
            return 0xFF000000 | (argb & 0xFFFFFF);
        double slope = northY == LayerData.NO_LAYER ? 0 : (y - northY) * 4.0 / (scale + 4);
        double diff = slope + (parity - 0.5) * 0.4;
        int mult;
        if (diff > 0.6)
            mult = 255;
        else if (diff < -0.6)
            mult = 180;
        else
            mult = 220;
        return 0xFF000000 | shadeRgb(argb, mult);
    }

    /** Smoothly darkens an ARGB color by {@code darkenFactor} (0..1), preserving its alpha byte. */
    public static int darkenRgb(int argb, float darkenFactor) {
        if (argb == 0 || darkenFactor <= 0f)
            return argb;
        float factor = Math.max(0f, 1f - darkenFactor);
        int a = argb & 0xFF000000;
        int r = Math.min(255, Math.max(0, (int) (((argb >> 16) & 0xFF) * factor)));
        int g = Math.min(255, Math.max(0, (int) (((argb >> 8) & 0xFF) * factor)));
        int b = Math.min(255, Math.max(0, (int) ((argb & 0xFF) * factor)));
        return a | (r << 16) | (g << 8) | b;
    }

    /** Allocation-free nearest vanilla map palette byte for a 24-bit RGB color ({@code 0x00RRGGBB}). */
    public static byte getNearestColor(int rgb24) {
        int key = rgb24 & 0xFFFFFF;
        Byte exact = colorMap.get(key);
        if (exact != null)
            return exact;
        Byte cached = rgbDistanceCache.get(key);
        if (cached != null)
            return cached;

        int r1 = (key >> 16) & 0xFF;
        int g1 = (key >> 8) & 0xFF;
        int b1 = key & 0xFF;

        int index = 4;
        long best = Long.MAX_VALUE;
        for (int i = 4; i < colors.length; i++) {
            Color c2 = colors[i];
            long distance = getDistanceRgb(r1, g1, b1, c2.getRed(), c2.getGreen(), c2.getBlue());
            if (distance < best) {
                best = distance;
                index = i;
            }
        }
        byte matched = (byte) index;
        rgbDistanceCache.put(key, matched);
        return matched;
    }

    public static byte withShade(byte mapColor, int shade) {
        return (byte) ((mapColor & ~3) | shade);
    }

    /** Vanilla water shading of an unshaded color by depth; {@code parity} is the map cell checkerboard bit. */
    public static byte waterShade(byte mapColor, int waterDepth, int parity) {
        double diff = waterDepth * 0.1 + parity * 0.2;
        if (diff < 0.5)
            return withShade(mapColor, SHADE_HIGH);
        if (diff > 0.9)
            return withShade(mapColor, SHADE_LOW);
        return withShade(mapColor, SHADE_NORMAL);
    }

    /**
     * Vanilla hillshade of an unshaded color against the Y drawn north of it ({@link LayerData#NO_LAYER} north = flat).
     * A {@code NO_LAYER} draw Y is a master cache color, already shaded, and is returned as is.
     * Transparent and water colors are returned as is: water is shaded by depth when baked.
     */
    public static byte hillshade(byte mapColor, int y, int northY, int scale, int parity) {
        int base = (mapColor & 0xFF) >> 2;
        if (y == LayerData.NO_LAYER || base == 0 || base == WATER_BASE)
            return mapColor;
        double slope = northY == LayerData.NO_LAYER ? 0 : (y - northY) * 4.0 / (scale + 4);
        double diff = slope + (parity - 0.5) * 0.4;
        if (diff > 0.6)
            return withShade(mapColor, SHADE_HIGH);
        if (diff < -0.6)
            return withShade(mapColor, SHADE_LOW);
        return withShade(mapColor, SHADE_NORMAL);
    }

    /**
     * Fast and thread safe version of deprecated MapPalette.matchColor(). It's cache can be cleared using ColorUtil.clearColorCache()
     */
    public static byte getNearestColor(Color color) {
        if (color.getAlpha() < 128) return 0;
        if (colorDistanceCache.containsKey(color))
            return colorDistanceCache.get(color);

        int index = 0;
        double best = -1;

        for (int i = 4; i < colors.length; i++) {
            double distance = getDistance(color, colors[i]);
            if (distance < best || best == -1) {
                best = distance;
                index = i;
            }
        }

        // Minecraft has 248 colors, some of which have negative byte representations
        var c = (byte) (index < 128 ? index : -129 + (index - 127));

        colorDistanceCache.put(color, c);
        return c;
    }

    /**
     * Darken a palette color by {@code darkenFactor} (0..1). Below {@link #DARKEN_KEEP_HUE_LIMIT} the result is the closest
     * of the same base color's four shades (so it clamps at the darkest one); above it, the nearest palette color.
     */
    public static byte darken(byte mapColor, float darkenFactor) {
        if (darkenFactor <= 0f) return mapColor;

        var table = darkenTables.computeIfAbsent(Float.floatToIntBits(darkenFactor), key -> buildDarkenTable(darkenFactor));
        return table[mapColor & 0xFF];
    }

    private static byte[] buildDarkenTable(float darkenFactor) {
        var table = new byte[256];
        float factor = Math.max(0f, 1f - darkenFactor);
        for (int index = 0; index < table.length; index++) {
            table[index] = (byte) index;
            // Transparent shades and indices past the palette stay as they are
            if (index < 4 || index >= colors.length)
                continue;

            Color base = colors[index];
            Color target = Color.fromRGB(
                    Math.min(255, Math.max(0, (int) (base.getRed() * factor))),
                    Math.min(255, Math.max(0, (int) (base.getGreen() * factor))),
                    Math.min(255, Math.max(0, (int) (base.getBlue() * factor)))
            );

            if (darkenFactor >= DARKEN_KEEP_HUE_LIMIT) {
                table[index] = getNearestColor(target);
                continue;
            }

            int best = index;
            double bestDistance = -1;
            for (int shade = index & ~3; shade < (index & ~3) + 4 && shade < colors.length; shade++) {
                double distance = getDistance(target, colors[shade]);
                if (bestDistance == -1 || distance < bestDistance) {
                    bestDistance = distance;
                    best = shade;
                }
            }
            table[index] = (byte) best;
        }
        return table;
    }

    private static double getDistance(@NotNull Color c1, @NotNull Color c2) {
        return getDistanceRgb(c1.getRed(), c1.getGreen(), c1.getBlue(), c2.getRed(), c2.getGreen(), c2.getBlue());
    }

    private static long getDistanceRgb(int r1, int g1, int b1, int r2, int g2, int b2) {
        // Paper start - Optimize color distance calculation by removing floating point math
        long rsum = r1 + r2; // Use sum instead of mean for no division
        long r = r1 - r2;
        long g = g1 - g2;
        long b = b1 - b2;
        // All weights are 512x their original to avoid floating point division
        long weightR = 1024 + rsum;
        long weightG = 2048;
        long weightB = 1024 + (255 * 2 - rsum);

        // Division by 256 here is unnecessary as this won't change the result of the sort
        return weightR * r * r + weightG * g * g + weightB * b * b;
        // Paper end
    }

    public static final Color[] colors = {
            // Start generate - MapPalette#colors
            Color.fromRGB(0x00000000),
            Color.fromRGB(0x00000000),
            Color.fromRGB(0x00000000),
            Color.fromRGB(0x00000000),
            Color.fromRGB(0x597D27),
            Color.fromRGB(0x6D9930),
            Color.fromRGB(0x7FB238),
            Color.fromRGB(0x435E1D),
            Color.fromRGB(0xAEA473),
            Color.fromRGB(0xD5C98C),
            Color.fromRGB(0xF7E9A3),
            Color.fromRGB(0x827B56),
            Color.fromRGB(0x8C8C8C),
            Color.fromRGB(0xABABAB),
            Color.fromRGB(0xC7C7C7),
            Color.fromRGB(0x696969),
            Color.fromRGB(0xB40000),
            Color.fromRGB(0xDC0000),
            Color.fromRGB(0xFF0000),
            Color.fromRGB(0x870000),
            Color.fromRGB(0x7070B4),
            Color.fromRGB(0x8A8ADC),
            Color.fromRGB(0xA0A0FF),
            Color.fromRGB(0x545487),
            Color.fromRGB(0x757575),
            Color.fromRGB(0x909090),
            Color.fromRGB(0xA7A7A7),
            Color.fromRGB(0x585858),
            Color.fromRGB(0x005700),
            Color.fromRGB(0x006A00),
            Color.fromRGB(0x007C00),
            Color.fromRGB(0x004100),
            Color.fromRGB(0xB4B4B4),
            Color.fromRGB(0xDCDCDC),
            Color.fromRGB(0xFFFFFF),
            Color.fromRGB(0x878787),
            Color.fromRGB(0x737681),
            Color.fromRGB(0x8D909E),
            Color.fromRGB(0xA4A8B8),
            Color.fromRGB(0x565861),
            Color.fromRGB(0x6A4C36),
            Color.fromRGB(0x825E42),
            Color.fromRGB(0x976D4D),
            Color.fromRGB(0x4F3928),
            Color.fromRGB(0x4F4F4F),
            Color.fromRGB(0x606060),
            Color.fromRGB(0x707070),
            Color.fromRGB(0x3B3B3B),
            Color.fromRGB(0x2D2DB4),
            Color.fromRGB(0x3737DC),
            Color.fromRGB(0x4040FF),
            Color.fromRGB(0x212187),
            Color.fromRGB(0x645432),
            Color.fromRGB(0x7B663E),
            Color.fromRGB(0x8F7748),
            Color.fromRGB(0x4B3F26),
            Color.fromRGB(0xB4B1AC),
            Color.fromRGB(0xDCD9D3),
            Color.fromRGB(0xFFFCF5),
            Color.fromRGB(0x878581),
            Color.fromRGB(0x985924),
            Color.fromRGB(0xBA6D2C),
            Color.fromRGB(0xD87F33),
            Color.fromRGB(0x72431B),
            Color.fromRGB(0x7D3598),
            Color.fromRGB(0x9941BA),
            Color.fromRGB(0xB24CD8),
            Color.fromRGB(0x5E2872),
            Color.fromRGB(0x486C98),
            Color.fromRGB(0x5884BA),
            Color.fromRGB(0x6699D8),
            Color.fromRGB(0x365172),
            Color.fromRGB(0xA1A124),
            Color.fromRGB(0xC5C52C),
            Color.fromRGB(0xE5E533),
            Color.fromRGB(0x79791B),
            Color.fromRGB(0x599011),
            Color.fromRGB(0x6DB015),
            Color.fromRGB(0x7FCC19),
            Color.fromRGB(0x436C0D),
            Color.fromRGB(0xAA5974),
            Color.fromRGB(0xD06D8E),
            Color.fromRGB(0xF27FA5),
            Color.fromRGB(0x804357),
            Color.fromRGB(0x353535),
            Color.fromRGB(0x414141),
            Color.fromRGB(0x4C4C4C),
            Color.fromRGB(0x282828),
            Color.fromRGB(0x6C6C6C),
            Color.fromRGB(0x848484),
            Color.fromRGB(0x999999),
            Color.fromRGB(0x515151),
            Color.fromRGB(0x35596C),
            Color.fromRGB(0x416D84),
            Color.fromRGB(0x4C7F99),
            Color.fromRGB(0x284351),
            Color.fromRGB(0x592C7D),
            Color.fromRGB(0x6D3699),
            Color.fromRGB(0x7F3FB2),
            Color.fromRGB(0x43215E),
            Color.fromRGB(0x24357D),
            Color.fromRGB(0x2C4199),
            Color.fromRGB(0x334CB2),
            Color.fromRGB(0x1B285E),
            Color.fromRGB(0x483524),
            Color.fromRGB(0x58412C),
            Color.fromRGB(0x664C33),
            Color.fromRGB(0x36281B),
            Color.fromRGB(0x485924),
            Color.fromRGB(0x586D2C),
            Color.fromRGB(0x667F33),
            Color.fromRGB(0x36431B),
            Color.fromRGB(0x6C2424),
            Color.fromRGB(0x842C2C),
            Color.fromRGB(0x993333),
            Color.fromRGB(0x511B1B),
            Color.fromRGB(0x111111),
            Color.fromRGB(0x151515),
            Color.fromRGB(0x191919),
            Color.fromRGB(0x0D0D0D),
            Color.fromRGB(0xB0A836),
            Color.fromRGB(0xD7CD42),
            Color.fromRGB(0xFAEE4D),
            Color.fromRGB(0x847E28),
            Color.fromRGB(0x409A96),
            Color.fromRGB(0x4FBCB7),
            Color.fromRGB(0x5CDBD5),
            Color.fromRGB(0x307370),
            Color.fromRGB(0x345AB4),
            Color.fromRGB(0x3F6EDC),
            Color.fromRGB(0x4A80FF),
            Color.fromRGB(0x274387),
            Color.fromRGB(0x009928),
            Color.fromRGB(0x00BB32),
            Color.fromRGB(0x00D93A),
            Color.fromRGB(0x00721E),
            Color.fromRGB(0x5B3C22),
            Color.fromRGB(0x6F4A2A),
            Color.fromRGB(0x815631),
            Color.fromRGB(0x442D19),
            Color.fromRGB(0x4F0100),
            Color.fromRGB(0x600100),
            Color.fromRGB(0x700200),
            Color.fromRGB(0x3B0100),
            Color.fromRGB(0x937C71),
            Color.fromRGB(0xB4988A),
            Color.fromRGB(0xD1B1A1),
            Color.fromRGB(0x6E5D55),
            Color.fromRGB(0x703919),
            Color.fromRGB(0x89461F),
            Color.fromRGB(0x9F5224),
            Color.fromRGB(0x542B13),
            Color.fromRGB(0x693D4C),
            Color.fromRGB(0x804B5D),
            Color.fromRGB(0x95576C),
            Color.fromRGB(0x4E2E39),
            Color.fromRGB(0x4F4C61),
            Color.fromRGB(0x605D77),
            Color.fromRGB(0x706C8A),
            Color.fromRGB(0x3B3949),
            Color.fromRGB(0x835D19),
            Color.fromRGB(0xA0721F),
            Color.fromRGB(0xBA8524),
            Color.fromRGB(0x624613),
            Color.fromRGB(0x485225),
            Color.fromRGB(0x58642D),
            Color.fromRGB(0x677535),
            Color.fromRGB(0x363D1C),
            Color.fromRGB(0x703637),
            Color.fromRGB(0x8A4243),
            Color.fromRGB(0xA04D4E),
            Color.fromRGB(0x542829),
            Color.fromRGB(0x281C18),
            Color.fromRGB(0x31231E),
            Color.fromRGB(0x392923),
            Color.fromRGB(0x1E1512),
            Color.fromRGB(0x5F4B45),
            Color.fromRGB(0x745C54),
            Color.fromRGB(0x876B62),
            Color.fromRGB(0x473833),
            Color.fromRGB(0x3D4040),
            Color.fromRGB(0x4B4F4F),
            Color.fromRGB(0x575C5C),
            Color.fromRGB(0x2E3030),
            Color.fromRGB(0x56333E),
            Color.fromRGB(0x693E4B),
            Color.fromRGB(0x7A4958),
            Color.fromRGB(0x40262E),
            Color.fromRGB(0x352B40),
            Color.fromRGB(0x41354F),
            Color.fromRGB(0x4C3E5C),
            Color.fromRGB(0x282030),
            Color.fromRGB(0x352318),
            Color.fromRGB(0x412B1E),
            Color.fromRGB(0x4C3223),
            Color.fromRGB(0x281A12),
            Color.fromRGB(0x35391D),
            Color.fromRGB(0x414624),
            Color.fromRGB(0x4C522A),
            Color.fromRGB(0x282B16),
            Color.fromRGB(0x642A20),
            Color.fromRGB(0x7A3327),
            Color.fromRGB(0x8E3C2E),
            Color.fromRGB(0x4B1F18),
            Color.fromRGB(0x1A0F0B),
            Color.fromRGB(0x1F120D),
            Color.fromRGB(0x251610),
            Color.fromRGB(0x130B08),
            Color.fromRGB(0x852122),
            Color.fromRGB(0xA3292A),
            Color.fromRGB(0xBD3031),
            Color.fromRGB(0x641919),
            Color.fromRGB(0x682C44),
            Color.fromRGB(0x7F3653),
            Color.fromRGB(0x943F61),
            Color.fromRGB(0x4E2133),
            Color.fromRGB(0x401114),
            Color.fromRGB(0x4F1519),
            Color.fromRGB(0x5C191D),
            Color.fromRGB(0x300D0F),
            Color.fromRGB(0x0F585E),
            Color.fromRGB(0x126C73),
            Color.fromRGB(0x167E86),
            Color.fromRGB(0x0B4246),
            Color.fromRGB(0x286462),
            Color.fromRGB(0x327A78),
            Color.fromRGB(0x3A8E8C),
            Color.fromRGB(0x1E4B4A),
            Color.fromRGB(0x3C1F2B),
            Color.fromRGB(0x4A2535),
            Color.fromRGB(0x562C3E),
            Color.fromRGB(0x2D1720),
            Color.fromRGB(0x0E7F5D),
            Color.fromRGB(0x119B72),
            Color.fromRGB(0x14B485),
            Color.fromRGB(0x0A5F46),
            Color.fromRGB(0x464646),
            Color.fromRGB(0x565656),
            Color.fromRGB(0x646464),
            Color.fromRGB(0x343434),
            Color.fromRGB(0x987B67),
            Color.fromRGB(0xBA967E),
            Color.fromRGB(0xD8AF93),
            Color.fromRGB(0x725C4D),
            Color.fromRGB(0x597569),
            Color.fromRGB(0x6D9081),
            Color.fromRGB(0x7FA796),
            Color.fromRGB(0x43584F),
    };

    static {
        colorMap = new ConcurrentHashMap<>();

        for (var i = 0; i < colors.length; i++) {
            colorMap.put(colors[i].asRGB(), (byte) (i < 128 ? i : -129 + (i - 127)));
        }
    }
}
