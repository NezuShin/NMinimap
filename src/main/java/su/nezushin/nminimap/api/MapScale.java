package su.nezushin.nminimap.api;

import org.jetbrains.annotations.Nullable;

/**
 * Supported minimap zoom scales.
 * <p>
 * {@link #CLOSEST} renders at 0.5 blocks per minimap pixel (each world block drawn as 2×2 pixels),
 * while {@link #CLOSE}..{@link #FARTHEST} render 1, 2, 4, and 8 blocks per pixel respectively.
 */
public enum MapScale {

    CLOSEST(0.5, 1, 2, -2, "0.5", "0_5"),
    CLOSE(1.0, 1, 1, 1, "1", "1"),
    MEDIUM(2.0, 2, 1, 2, "2", "2"),
    FAR(4.0, 4, 1, 4, "4", "4"),
    FARTHEST(8.0, 8, 1, 8, "8", "8");

    private final double factor;
    private final int tileScale;
    private final int pixelsPerCell;
    private final int dbValue;
    private final String label;
    private final String permissionSuffix;

    MapScale(double factor, int tileScale, int pixelsPerCell, int dbValue, String label, String permissionSuffix) {
        this.factor = factor;
        this.tileScale = tileScale;
        this.pixelsPerCell = pixelsPerCell;
        this.dbValue = dbValue;
        this.label = label;
        this.permissionSuffix = permissionSuffix;
    }

    /** World blocks per minimap pixel (0.5, 1, 2, 4, or 8). */
    public double factor() {
        return factor;
    }

    /** Chunk tile grid scale to sample from (always divides 16: 1, 2, 4, or 8). */
    public int tileScale() {
        return tileScale;
    }

    /** Cells per chunk axis in the sampled tile grid ({@code 16 / tileScale}). */
    public int chunkSize() {
        return 16 / tileScale;
    }

    /** Minimap pixels drawn per sampled cell along each axis (2 for {@link #CLOSEST}, 1 otherwise). */
    public int pixelsPerCell() {
        return pixelsPerCell;
    }

    /** Integer value persisted in the database {@code scale} column. */
    public int dbValue() {
        return dbValue;
    }

    /** Human-readable value used in commands and placeholders (e.g. {@code "0.5"}, {@code "1"}). */
    public String label() {
        return label;
    }

    /** Suffix for {@code nminimap.scale.<suffix>} (e.g. {@code "0_5"}, {@code "1"}). */
    public String permissionSuffix() {
        return permissionSuffix;
    }

    /** Full permission node required when {@code scale.use-permission} is enabled. */
    public String permission() {
        return "nminimap.scale." + permissionSuffix;
    }

    /** Resolves a persisted DB integer value. Unknown/legacy values fall back to {@link #CLOSE}. */
    public static MapScale fromDbValue(int raw) {
        for (var value : values()) {
            if (value.dbValue == raw)
                return value;
        }
        return CLOSE;
    }

    /** Resolves a numeric scale factor (0.5, 1, 2, 4, 8), or {@code null} if unsupported. */
    public static @Nullable MapScale fromFactor(double factor) {
        for (var value : values()) {
            if (Double.compare(value.factor, factor) == 0)
                return value;
        }
        return null;
    }

    /** Resolves a numeric scale factor, returning {@code fallback} if unsupported. */
    public static MapScale fromFactorOrDefault(double factor, MapScale fallback) {
        var resolved = fromFactor(factor);
        return resolved != null ? resolved : fallback;
    }

    /** Parses a command argument ({@code "0.5"}, {@code "1"}, {@code "2"}, {@code "4"}, {@code "8"}), or {@code null}. */
    public static @Nullable MapScale parse(@Nullable String input) {
        if (input == null)
            return null;
        var trimmed = input.trim();
        for (var value : values()) {
            if (value.label.equals(trimmed))
                return value;
        }
        return null;
    }
}
