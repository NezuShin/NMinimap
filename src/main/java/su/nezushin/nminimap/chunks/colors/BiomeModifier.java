package su.nezushin.nminimap.chunks.colors;

import java.util.Locale;

/**
 * Biome tint channel applied to a block's base RGB color.
 */
public enum BiomeModifier {
    NONE,
    GRASS,
    FOLIAGE,
    DRY_FOLIAGE,
    WATER;

    public static BiomeModifier parse(String raw) {
        if (raw == null || raw.isBlank())
            return NONE;
        String norm = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (norm) {
            case "NONE", "FALSE" -> NONE;
            case "GRASS" -> GRASS;
            case "FOLIAGE", "LEAVES" -> FOLIAGE;
            case "DRY_FOLIAGE" -> DRY_FOLIAGE;
            case "WATER" -> WATER;
            default -> throw new IllegalArgumentException("Unknown biome modifier: " + raw);
        };
    }
}
