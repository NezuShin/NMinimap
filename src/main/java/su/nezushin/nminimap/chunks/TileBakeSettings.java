package su.nezushin.nminimap.chunks;

import org.bukkit.Material;
import org.bukkit.World;
import su.nezushin.nminimap.util.PerWorldSettingsUtil;
import su.nezushin.nminimap.util.config.Config;
import su.nezushin.nminimap.util.config.UndergroundLayer;
import su.nezushin.nminimap.util.config.WaterRenderingSettings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * The scan inputs that produced a tile. Stored on the tile and in the disk cache so a config
 * change (max-layers, min-air-gap, layer-skip, Y range, ceiling skip, water rendering) forces a re-render.
 */
public record TileBakeSettings(int maxLayers, int minAirGap, int minY, int maxY,
                               boolean skipCeiling, boolean hasCeiling,
                               String colorProvider,
                               List<String> skipBlocks, List<String> ceilingBlocks,
                               WaterRenderingSettings waterRendering,
                               int biomeBlendRadius) {

    public TileBakeSettings {
        colorProvider = colorProvider != null ? colorProvider : "vanilla";
        skipBlocks = List.copyOf(skipBlocks);
        ceilingBlocks = List.copyOf(ceilingBlocks);
        waterRendering = (waterRendering != null ? waterRendering : WaterRenderingSettings.DEFAULT_VANILLA).canonical();
        biomeBlendRadius = Math.max(0, Math.min(7, biomeBlendRadius));
    }

    public static TileBakeSettings current(World world, UndergroundLayer layer) {
        int maxY = PerWorldSettingsUtil.getMaxY(world);
        if (layer != null)
            maxY = Math.min(maxY, layer.renderFromY());
        int blendRadius = Config.blockColorProvider.usesBiomes() ? Config.biomeBlendRadius : 0;
        return new TileBakeSettings(
                Config.multiLayerMaxLayers,
                Config.multiLayerMinAirGap,
                PerWorldSettingsUtil.getMinY(world),
                maxY,
                PerWorldSettingsUtil.getSkipCeiling(world),
                world.hasCeiling(),
                Config.blockColorProvider.id(),
                names(Config.multiLayerSkipBlocks),
                names(PerWorldSettingsUtil.getCeilingBlocks(world)),
                PerWorldSettingsUtil.getWaterRendering(world),
                blendRadius);
    }

    private static List<String> names(Set<Material> materials) {
        if (materials == null || materials.isEmpty())
            return List.of();
        var names = new ArrayList<String>(materials.size());
        for (var material : materials)
            names.add(material.name());
        Collections.sort(names);
        return names;
    }
}
