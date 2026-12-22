package su.nezushin.nminimap.chunks.colors;

import org.bukkit.ChunkSnapshot;

/**
 * Uses Bukkit's vanilla map color for each block ({@code BlockData#getMapColor()}).
 */
public final class VanillaBlockColorProvider implements BlockColorProvider {

    public static final VanillaBlockColorProvider INSTANCE = new VanillaBlockColorProvider();

    private VanillaBlockColorProvider() {
    }

    @Override
    public String id() {
        return "vanilla";
    }

    @Override
    public int getBlockRgb(ChunkSnapshot chunk, int x, int y, int z) {
        return chunk.getBlockData(x, y, z).getMapColor().asRGB() & 0xFFFFFF;
    }
}
