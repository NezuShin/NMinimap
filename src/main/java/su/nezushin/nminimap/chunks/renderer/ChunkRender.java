package su.nezushin.nminimap.chunks.renderer;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.chunks.BlockDataInfo;
import su.nezushin.nminimap.chunks.ChunkEntry;
import su.nezushin.nminimap.chunks.ChunkManager;
import su.nezushin.nminimap.chunks.ChunkTile;
import su.nezushin.nminimap.chunks.LayerData;
import su.nezushin.nminimap.chunks.TileBakeSettings;
import su.nezushin.nminimap.chunks.colors.BlockColorProvider;
import su.nezushin.nminimap.util.ChunkLoadingUtil;
import su.nezushin.nminimap.util.ColorUtil;
import su.nezushin.nminimap.util.PerWorldSettingsUtil;
import su.nezushin.nminimap.util.RenderUtil;
import su.nezushin.nminimap.util.config.Config;
import su.nezushin.nminimap.util.config.WaterRenderingSettings;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Level;

public class ChunkRender {

    private static final int[] SCALES = {1, 2, 4, 8};

    public void renderChunk(ChunkEntry chunk) {
        var chunkManager = NMinimap.getInstance().getChunkManager();
        var world = chunk.getWorld();
        if (world == null) {
            chunkManager.finishChunkJob(chunk);
            return;
        }

        var colorProvider = Config.blockColorProvider;
        int blendRadius = colorProvider.usesBiomes() ? Config.biomeBlendRadius : 0;

        CompletableFuture<Supplier<ChunkSnapshot>> futureChunk = ChunkLoadingUtil.getChunkSnapshotAt(world, chunk.x(), chunk.z());

        if (blendRadius <= 0) {
            futureChunk.whenComplete((c, ex) -> {
                if (ex != null) {
                    chunkManager.finishChunkJob(chunk);
                    NMinimap.getInstance().getLogger().log(Level.SEVERE, "Failed to render chunk tile", ex);
                    return;
                }
                if (c == null) {
                    chunkManager.finishChunkJob(chunk);
                    return;
                }
                renderAsync(chunk, world, chunkManager, c, null, 0, colorProvider);
            });
            return;
        }

        @SuppressWarnings("unchecked")
        CompletableFuture<Supplier<ChunkSnapshot>>[] allFutures = new CompletableFuture[9];
        allFutures[4] = futureChunk;

        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0)
                    continue;
                int slot = (dx + 1) + (dz + 1) * 3;
                var neighborEntry = new ChunkEntry(chunk.world(), chunk.x() + dx, chunk.z() + dz, null);
                chunkManager.markNeighborChunkLoading(neighborEntry);
                allFutures[slot] = ChunkLoadingUtil.getBiomeSnapshotAt(world, chunk.x() + dx, chunk.z() + dz)
                        .handle((supplier, ex) -> {
                            chunkManager.unmarkNeighborChunkLoading(neighborEntry);
                            return ex == null ? supplier : null;
                        });
            }
        }

        CompletableFuture.allOf(allFutures).whenComplete((ignored, ignoredEx) -> {
            if (futureChunk.isCompletedExceptionally()) {
                chunkManager.finishChunkJob(chunk);
                futureChunk.whenComplete((c, ex) -> {
                    if (ex != null)
                        NMinimap.getInstance().getLogger().log(Level.SEVERE, "Failed to render chunk tile", ex);
                });
                return;
            }
            Supplier<ChunkSnapshot> centerSupplier = futureChunk.join();
            if (centerSupplier == null) {
                chunkManager.finishChunkJob(chunk);
                return;
            }
            @SuppressWarnings("unchecked")
            Supplier<ChunkSnapshot>[] neighborSuppliers = new Supplier[9];
            for (int i = 0; i < 9; i++) {
                if (i != 4)
                    neighborSuppliers[i] = allFutures[i].join();
            }
            renderAsync(chunk, world, chunkManager, centerSupplier, neighborSuppliers, blendRadius, colorProvider);
        });
    }

    private void renderAsync(ChunkEntry chunk, World world, ChunkManager chunkManager,
                             Supplier<ChunkSnapshot> centerSupplier, Supplier<ChunkSnapshot>[] neighborSuppliers,
                             int blendRadius, BlockColorProvider colorProvider) {
        try {
            NMinimap.async(() -> {
                try {
                    var hasCeiling = world.hasCeiling();
                    int minY = Math.max(world.getMinHeight(), PerWorldSettingsUtil.getMinY(world));
                    boolean skipCeiling = PerWorldSettingsUtil.getSkipCeiling(world);
                    Set<Material> ceilingBlocks = PerWorldSettingsUtil.getCeilingBlocks(world);
                    var chunkSnapshot = centerSupplier.get();

                    ChunkSnapshot[] neighbors = null;
                    if (neighborSuppliers != null) {
                        neighbors = new ChunkSnapshot[9];
                        neighbors[4] = chunkSnapshot;
                        for (int i = 0; i < 9; i++) {
                            if (i != 4 && neighborSuppliers[i] != null) {
                                try {
                                    neighbors[i] = neighborSuppliers[i].get();
                                } catch (Exception ignored) {
                                    // Neighbor unloaded or unreadable — skip gracefully in biome blend
                                }
                            }
                        }
                    }

                    // Inclusive block Y; default config max is unbounded, so clamp to the world
                    int maxY = Math.min(PerWorldSettingsUtil.getMaxY(world), world.getMaxHeight() - 1);
                    if (chunk.layer() != null)
                        maxY = Math.min(maxY, chunk.layer().renderFromY());

                    int maxLayers = Config.multiLayerMaxLayers;
                    int minAirGap = Config.multiLayerMinAirGap;
                    var water = PerWorldSettingsUtil.getWaterRendering(world);

                    @SuppressWarnings("unchecked")
                    List<BlockDataInfo>[] columns = new List[16 * 16];
                    for (var x = 0; x < 16; x++) {
                        for (var z = 0; z < 16; z++) {
                            columns[x + (z * 16)] = RenderUtil.getBlockLayersAt(chunkSnapshot, neighbors, x, z,
                                    minY, maxY, hasCeiling, skipCeiling, ceilingBlocks, maxLayers, minAirGap,
                                    colorProvider, water.maxSampledDepth(), blendRadius);
                        }
                    }

                    var tile = bake(columns, TileBakeSettings.current(world, chunk.layer()), water);
                    chunkManager.getLoadedTiles().put(chunk, tile);
                    chunkManager.getLastChunkUse().put(chunk, System.currentTimeMillis());
                    chunkManager.getChunkCache().saveToCache(chunk, tile);
                } catch (Exception e) {
                    NMinimap.getInstance().getLogger().log(Level.SEVERE, "Failed to render chunk tile", e);
                } finally {
                    chunkManager.finishChunkJob(chunk);
                }
            });
        } catch (Exception e) {
            chunkManager.finishChunkJob(chunk);
            NMinimap.getInstance().getLogger().log(Level.SEVERE, "Failed to render chunk tile", e);
        }
    }

    /** Bake the open spaces of the 16×16 columns ({@code x + z * 16}) into per-scale layer grids. */
    private static ChunkTile bake(List<BlockDataInfo>[] columns, TileBakeSettings bakeSettings,
                                  WaterRenderingSettings water) {
        int layerCount = 1;
        for (var layers : columns)
            layerCount = Math.max(layerCount, layers.size());

        List<LayerData> baked = new ArrayList<>(layerCount);
        for (int layerIndex = 0; layerIndex < layerCount; layerIndex++)
            baked.add(new LayerData(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>()));

        for (var scale : SCALES) {
            int size = 16 / scale;
            for (var layer : baked) {
                layer.scales().put(scale, new int[size * size]);
                layer.draws().put(scale, emptyGrid(size));
                layer.floors().put(scale, emptyGrid(size));
                layer.tops().put(scale, emptyGrid(size));
            }

            for (var x = 0; x < size; x++) {
                for (var z = 0; z < size; z++) {
                    int idx = x + (z * size);
                    // One real column per cell keeps its layers physically consistent
                    var cell = scale == 1 ? columns[idx] : representative(columns, x, z, scale);
                    for (int layerIndex = 0; layerIndex < cell.size(); layerIndex++) {
                        var anchor = cell.get(layerIndex);
                        var info = scale == 1 ? anchor : RenderUtil.getMostCommonBlockData(columns, x, z, scale, anchor);
                        if (info.drawY() == LayerData.NO_LAYER)
                            continue;

                        var layer = baked.get(layerIndex);
                        int drawY = info.waterDepth() > 0 && water.mode() == WaterRenderingSettings.Mode.DISABLED
                                ? info.bottomY()
                                : info.drawY();
                        layer.scales().get(scale)[idx] = bakeColor(info, x, z, water);
                        layer.draws().get(scale)[idx] = (short) drawY;
                        layer.floors().get(scale)[idx] = (short) info.floorY();
                        layer.tops().get(scale)[idx] = (short) info.topY();
                    }
                }
            }
        }
        return new ChunkTile(baked, bakeSettings);
    }

    /** Column of a {@code scale}² cell with the most layers, nearest to the cell center on ties. */
    private static List<BlockDataInfo> representative(List<BlockDataInfo>[] columns, int x, int z, int scale) {
        List<BlockDataInfo> best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (var dx = 0; dx < scale; dx++)
            for (var dz = 0; dz < scale; dz++) {
                var layers = columns[((x * scale) + dx) + (((z * scale) + dz) * 16)];
                int offsetX = 2 * dx - (scale - 1);
                int offsetZ = 2 * dz - (scale - 1);
                int distance = offsetX * offsetX + offsetZ * offsetZ;
                if (best == null || layers.size() > best.size()
                        || (layers.size() == best.size() && distance < bestDistance)) {
                    best = layers;
                    bestDistance = distance;
                }
            }
        return best;
    }

    /** Hillshade is applied when composing the map; water gets its depth/transparent shading here. */
    private static int bakeColor(BlockDataInfo info, int x, int z, WaterRenderingSettings water) {
        if (info.waterDepth() > 0) {
            return switch (water.mode()) {
                case VANILLA -> ColorUtil.waterShadeRgb(info.rgb(), info.waterDepth(), (x + z) & 1);
                case DEPTH -> ColorUtil.waterDepthRgb(info.bottomRgb(), info.rgb(), info.waterDepth(), (x + z) & 1, water);
                case DISABLED -> LayerData.ALPHA_OPAQUE | (info.bottomRgb() & 0xFFFFFF);
            };
        }
        return LayerData.ALPHA_OPAQUE | (info.rgb() & 0xFFFFFF);
    }

    private static short[] emptyGrid(int size) {
        var grid = new short[size * size];
        Arrays.fill(grid, LayerData.NO_LAYER);
        return grid;
    }
}
