package su.nezushin.nminimap.util.config;

/**
 * Water rendering configuration (global default or per-world override).
 */
public record WaterRenderingSettings(
        Mode mode,
        float minOpacity,
        float maxOpacity,
        int depthForMaxOpacity,
        int maxSampledDepth,
        float underwaterDarken,
        boolean checkerboard
) {
    public enum Mode { VANILLA, DEPTH, DISABLED }

    public static final WaterRenderingSettings DEFAULT_VANILLA =
            new WaterRenderingSettings(Mode.VANILLA, 0.25f, 0.85f, 16, 16, 0.25f, false);

    public WaterRenderingSettings {
        mode = mode != null ? mode : Mode.VANILLA;
        minOpacity = clamp(minOpacity);
        maxOpacity = clamp(maxOpacity);
        if (maxOpacity < minOpacity)
            maxOpacity = minOpacity;
        depthForMaxOpacity = Math.max(1, depthForMaxOpacity);
        maxSampledDepth = Math.max(1, maxSampledDepth);
        underwaterDarken = clamp(underwaterDarken);
    }

    /** Progress in {@code [0, 1]} for a positive water depth ({@code 1} -> 0, {@code depthForMaxOpacity} -> 1). */
    public float depthProgress(int depth) {
        if (depthForMaxOpacity <= 1)
            return 1f;
        if (depth <= 1)
            return 0f;
        return Math.min(1f, (depth - 1) / (float) (depthForMaxOpacity - 1));
    }

    /** Canonical form for cache-invalidation comparison: ignores fields unused by the active mode. */
    public WaterRenderingSettings canonical() {
        return switch (mode) {
            case VANILLA -> new WaterRenderingSettings(Mode.VANILLA, 0f, 0f, 1, Math.min(maxSampledDepth, 10), 0f, false);
            case DISABLED -> new WaterRenderingSettings(Mode.DISABLED, 0f, 0f, 1, 1, 0f, false);
            case DEPTH -> this;
        };
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
