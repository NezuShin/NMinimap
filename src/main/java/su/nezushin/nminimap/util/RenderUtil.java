package su.nezushin.nminimap.util;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Color;
import org.bukkit.Material;
import su.nezushin.nminimap.chunks.BlockDataInfo;

import java.util.*;

public class RenderUtil {

    private static final Set<Material> transparent;


    static {
        transparent = EnumSet.noneOf(Material.class);

        // Map color NONE: look through these when picking the surface color (glass, air, rails, ...).
        // Snow/carpets/flowers have real map colors and must stay drawable.
        for (var material : Material.values()) {
            if (material.isLegacy() || !material.isBlock())
                continue;
            try {
                if (material.createBlockData().getMapColor().asRGB() == 0)
                    transparent.add(material);
            } catch (Exception ignored) {
                // Some materials cannot create block data on this server build
            }
        }
    }

    public static boolean isTransparent(Material material) {
        return transparent.contains(material);
    }

    /**
     * Highest Y to start scanning from. {@link ChunkSnapshot#getHighestBlockYAt} uses the
     * MOTION_BLOCKING heightmap (Paper/Spigot), which omits non-solid cover like snow layers,
     * carpets, and flowers — walk up through non-air so those still get drawn.
     */
    private static int topSurfaceY(ChunkSnapshot c, int x, int z, int minY, int maxY) {
        int y = Math.max(Math.min(c.getHighestBlockYAt(x, z), maxY), minY);
        while (y < maxY) {
            var above = c.getBlockType(x, y + 1, z);
            if (above.isAir())
                break;
            y++;
        }
        return y;
    }

    public static int getHighestNonTransparentBlockAt(ChunkSnapshot c, int x, int z, int minY, int maxY, boolean hasCeiling, boolean skipCeiling, Set<Material> ceilingBlocks) {
        var y = topSurfaceY(c, x, z, minY, maxY);

        if (skipCeiling && hasCeiling && ceilingBlocks.contains(c.getBlockType(x, y, z)))//skip ceiling if needed
            while (y > minY && !isTransparent(c.getBlockType(x, y, z))) {
                y--;
            }

        while (y > minY && isTransparent(c.getBlockType(x, y, z))) {
            y--;
        }
        return y;
    }

    public static int getWaterDepth(ChunkSnapshot c, int x, int y, int z, int min, int minWorldY) {
        int level = y - 1;
        while (y > min && y > minWorldY && c.getBlockType(x, y--, z) == Material.WATER) {
        }
        return level - y;
    }

    public static BlockDataInfo getHighestBlockDataAt(ChunkSnapshot c, int x, int z, int minY, int maxY, boolean hasCeiling, boolean skipCeiling, Set<Material> ceilingBlocks) {
        var y = Math.max(getHighestNonTransparentBlockAt(c, x, z, minY, maxY, hasCeiling, skipCeiling, ceilingBlocks), minY);

        var blockData = c.getBlockData(x, y, z);
        var waterDepth = 0;

        if (blockData.getMaterial() == Material.WATER) {
            waterDepth = getWaterDepth(c, x, y, z, y - 12, minY);
        }

        return new BlockDataInfo(blockData.getMapColor(), y, waterDepth);
    }

    public static BlockDataInfo getMostCommonOpaqueBlockBlockData(BlockDataInfo[] infoArray, int x, int z, int scale) {
        if (scale == 1)
            return infoArray[x + (z * 16)];


        // Insertion-ordered so ties go to the first color seen. HashMap order depends on
        // Color.hashCode(), which changes on every JVM start.
        Map<Color, Integer> map = new LinkedHashMap<>();
        Map<Color, Integer> yLevel = new HashMap<>();
        Map<Color, Integer> waterDepth = new HashMap<>();
        for (var i = 0; i < scale; i++)
            for (var dx = 0; dx <= i; dx++)
                for (var dz = 0; dz <= i; dz++) {
                    var info = infoArray[((x * scale) + dx) + (((z * scale) + dz) * 16)];
                    var color = info.color();

                    map.put(color, map.getOrDefault(color, 0) + 1);
                    yLevel.put(color, info.yLevel());
                    waterDepth.put(color, Math.max(info.waterDepth(), waterDepth.getOrDefault(color, 0)));
                }
        Color data = null;
        int bestCount = 0;
        for (var entry : map.entrySet()) {
            if (entry.getValue() > bestCount) { // strict '>' keeps the first-seen colour on a tie
                bestCount = entry.getValue();
                data = entry.getKey();
            }
        }

        return new BlockDataInfo(data, yLevel.get(data), waterDepth.get(data));
    }

}
