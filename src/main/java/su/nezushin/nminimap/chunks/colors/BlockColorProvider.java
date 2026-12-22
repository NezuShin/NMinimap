package su.nezushin.nminimap.chunks.colors;

import org.bukkit.ChunkSnapshot;

/**
 * Resolves a block in a chunk snapshot to a 24-bit RGB color ({@code 0x00RRGGBB}).
 * Implementations carry a stable {@link #id()} stored in tile bake settings so switching
 * color sources automatically invalidates incompatible cached tiles.
 */
public interface BlockColorProvider {

    String id();

    /**
     * Whether this provider reads biome information from {@link ChunkSnapshot#getBiome(int, int, int)}.
     * Controls whether chunk snapshots include biome data.
     */
    default boolean usesBiomes() {
        return false;
    }

    /**
     * Returns the 24-bit RGB color ({@code 0x00RRGGBB}) of the block at {@code (x, y, z)}.
     */
    int getBlockRgb(ChunkSnapshot chunk, int x, int y, int z);

    /**
     * Returns the 24-bit RGB color ({@code 0x00RRGGBB}) of the block at {@code (x, y, z)}, optionally
     * blending biome tints across a 3×3 chunk neighborhood ({@code neighbors[(dx + 1) + (dz + 1) * 3]},
     * center at index {@code 4}) with the given {@code biomeBlendRadius} ({@code 0} = no blend).
     */
    default int getBlockRgb(ChunkSnapshot chunk, ChunkSnapshot[] neighbors, int x, int y, int z, int biomeBlendRadius) {
        return getBlockRgb(chunk, x, y, z);
    }
}
