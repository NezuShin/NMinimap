package su.nezushin.nminimap.player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.NumberConversions;
import su.nezushin.anvil.orm.SqlFlag;
import su.nezushin.anvil.orm.SqlType;
import su.nezushin.anvil.orm.table.AnvilORMSerializable;
import su.nezushin.anvil.orm.table.SqlColumn;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.api.MapCanvas;
import su.nezushin.nminimap.api.MapScale;
import su.nezushin.nminimap.api.events.AsyncFrameRenderEvent;
import su.nezushin.nminimap.api.events.AsyncMapRenderEvent;
import su.nezushin.nminimap.api.events.AsyncMarkerRenderEvent;
import su.nezushin.nminimap.chunks.ChunkEntry;
import su.nezushin.nminimap.chunks.ChunkManager;
import su.nezushin.nminimap.chunks.ChunkTile;
import su.nezushin.nminimap.chunks.LayerData;
import su.nezushin.nminimap.frames.FrameLayer;
import su.nezushin.nminimap.packets.encoding.PaletteMapEncoder;
import su.nezushin.nminimap.packets.encoding.RgbMapEncoder;
import su.nezushin.nminimap.resourcepack.ResourcepackManager;
import su.nezushin.nminimap.util.ColorUtil;
import su.nezushin.nminimap.util.DisallowedWorldsUtil;
import su.nezushin.nminimap.util.config.Config;
import su.nezushin.nminimap.util.config.Permission;
import su.nezushin.nminimap.util.config.UndergroundLayer;

import java.util.ArrayList;
import java.util.Arrays;

public class NMapPlayer implements AnvilORMSerializable {

    private static final int[][] NEIGHBOURS = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}};


    private Player player;

    private transient volatile UndergroundLayer activeLayer;

    private transient volatile PlayerCavity lastCavity;

    @SqlColumn(type = SqlType.VARCHAR, flags = SqlFlag.PRIMARY_KEY)
    private String id;
    @SqlColumn(type = SqlType.VARCHAR)
    private String name;

    @SqlColumn(type = SqlType.INT, name = "scale")
    private int intScale = MapScale.CLOSE.dbValue();

    private MapScale scale = MapScale.CLOSE;
    @SqlColumn(type = SqlType.BOOLEAN)
    private boolean enabled = false, isRight, isRound, radarEnabled = true;

    @SqlColumn(type = SqlType.VARCHAR)
    private String frame;

    @SqlColumn(type = SqlType.INT)
    private int uiScale = 0;


    private final int[] lastSentMapHashes = new int[4];
    private int lastSentMarkersHash;
    private int lastWorldHash;

    private boolean worldAllowed, entitiesSpawned;
    private boolean isBedrockPlayer;


    public NMapPlayer(Player player, boolean enabled) {
        this.setPlayer(player);
        this.enabled = enabled;
        checkWorldAllowed();
    }

    public NMapPlayer() {
    }

    public void onQuit() {
        NMinimap.getInstance().getPacketManager().removeEntities(this.player);
        if (NMinimap.getInstance().isEnabled())
            NMinimap.getInstance().getModCompatibilityManager().resetModMinimap(this.player);
    }

    public void sendMap() {
        if (!enabled || !player.isValid() || player.isDead())
            return;

        if (!checkWorldAllowed())
            return;

        NMinimap.async(() -> {
            var uiScale = this.uiScale;
            var canvas = prepareMap();
            var encoder = Config.rgbMode ? RgbMapEncoder.INSTANCE : PaletteMapEncoder.INSTANCE;
            var packets = encoder.encode(canvas, isRight, isRound, uiScale);
            var packetManager = NMinimap.getInstance().getPacketManager();
            for (var packet : packets) {
                int hash = Arrays.hashCode(packet.data()) * 31 + ((packet.width() << 16) | packet.height());
                int slot = packet.slot();
                if (hash != lastSentMapHashes[slot]) {
                    lastSentMapHashes[slot] = hash;
                    packetManager.sendMapData(player, packet);
                }
            }


            var markers = prepareMarkers();
            var hashCode = markers.hashCode() * 31 + uiScale;
            if (hashCode != lastSentMarkersHash) {
                lastSentMarkersHash = hashCode;
                packetManager.sendMarkerData(player, markers, uiScale);
            }

        });
    }

    //Spawn/remove item frame and text display for player
    public void respawnEntities(boolean force) {
        if (entitiesSpawned && (!enabled || !worldAllowed)) {
            NMinimap.getInstance().getPacketManager().removeEntities(player);
            entitiesSpawned = false;
            Arrays.fill(lastSentMapHashes, 0);
        } else if ((!entitiesSpawned || force) && enabled && worldAllowed) {
            NMinimap.getInstance().getPacketManager().spawnEntities(player);
            entitiesSpawned = true;
            Arrays.fill(lastSentMapHashes, 0);
        }
    }

    private boolean checkWorldAllowed() {
        if (player.getWorld().getName().hashCode() == lastWorldHash)
            return worldAllowed;

        worldAllowed = DisallowedWorldsUtil.isAllowed(player.getWorld());
        lastWorldHash = player.getWorld().getName().hashCode();
        respawnEntities(false);
        return worldAllowed;
    }

    private MapCanvas prepareMap() {
        var chunkManager = NMinimap.getInstance().getChunkManager();

        var px = player.getLocation().getBlockX();
        var pz = player.getLocation().getBlockZ();

        var mapSize = Config.mapPixelSize;
        var half = mapSize / 2;

        // Capture once — this.scale can change concurrently via setScale()
        final MapScale mapScale = getScale();
        final int tileScale = mapScale.tileScale();
        final int chunkSize = mapScale.chunkSize();
        final int cellPx = mapScale.pixelsPerCell();
        final int origin = half - (cellPx - 1);
        final int minCell = Math.floorDiv(-origin, cellPx);
        final int maxCell = Math.floorDiv((mapSize - 1) - origin, cellPx);
        final int gridW = maxCell - minCell + 1;
        var canvas = new MapCanvas(mapSize, mapSize);
        var pixels = canvas.getRawPixels();
        var world = player.getWorld();
        var worldName = world.getName();
        final int playerY = player.getLocation().getBlockY();
        final var layer = this.activeLayer;

        final var cavity = findPlayerCavity(chunkManager, worldName, px, playerY, pz, layer);
        final boolean underground = !cavity.sky();
        final boolean useConnected = underground && Config.multiLayerConnectedCaves;

        final int gridH = gridW + 1; // row 0 corresponds to gz = -1 (hillshade seed)
        ChunkTile[] cellTiles = null;
        byte[] cellIdxX = null;
        byte[] cellIdxZ = null;
        boolean[] cellOutside = null;
        int[] connectedLayers = null;

        if (useConnected) {
            int cellCount = gridW * gridH;
            cellTiles = new ChunkTile[cellCount];
            cellIdxX = new byte[cellCount];
            cellIdxZ = new byte[cellCount];
            cellOutside = layer != null ? new boolean[cellCount] : null;
            int maxLayerCount = 1;
            long now = System.currentTimeMillis();

            for (var gx = 0; gx < gridW; gx++) {
                var bx = minCell + gx;
                var wx = px + bx * tileScale;
                var cx = Math.floorDiv(wx, 16);
                var idxX = (byte) Math.floorDiv(Math.floorMod(wx, 16), tileScale);
                int lastCz = Integer.MIN_VALUE;
                boolean lastOutside = false;
                ChunkTile lastTile = null;

                for (var gy = 0; gy < gridH; gy++) {
                    var bz = minCell + (gy - 1);
                    var wz = pz + bz * tileScale;
                    var cz = Math.floorDiv(wz, 16);
                    var idxZ = (byte) Math.floorDiv(Math.floorMod(wz, 16), tileScale);

                    boolean outsideLayer = layer != null && !NMinimap.getInstance().getWorldGuardManager()
                            .isInsideLayer(new Location(world, wx, layer.renderFromY(), wz), layer);

                    ChunkTile tile;
                    if (lastTile != null && cz == lastCz && outsideLayer == lastOutside) {
                        tile = lastTile;
                    } else {
                        var chunk = new ChunkEntry(worldName, cx, cz, outsideLayer ? null : layer);
                        tile = chunkManager.getOrRenderChunk(chunk);
                        chunkManager.getLastChunkUse().put(chunk, now);
                        lastCz = cz;
                        lastOutside = outsideLayer;
                        lastTile = tile;
                    }

                    int cell = gx + gy * gridW;
                    cellTiles[cell] = tile;
                    cellIdxX[cell] = idxX;
                    cellIdxZ[cell] = idxZ;
                    if (cellOutside != null)
                        cellOutside[cell] = outsideLayer;
                    maxLayerCount = Math.max(maxLayerCount, tile.layerCount());
                }
            }

            connectedLayers = computeConnectedLayers(
                    cellTiles, cellIdxX, cellIdxZ, cellOutside,
                    gridW, gridH, -minCell, -minCell + 1, tileScale, chunkSize, cellPx,
                    playerY, cavity, maxLayerCount);
        }

        for (var gx = 0; gx < gridW; gx++) {
            int bx = minCell + gx;
            int northY = LayerData.NO_LAYER;
            // Row -1 is not drawn, it only seeds the hillshade of row 0
            for (var gz = -1; gz < gridW; gz++) {
                int bz = minCell + gz;
                ChunkTile tile;
                int indexXX;
                int indexZZ;
                boolean outsideLayer;
                int cell = gx + (gz + 1) * gridW;

                if (useConnected) {
                    tile = cellTiles[cell];
                    indexXX = cellIdxX[cell];
                    indexZZ = cellIdxZ[cell];
                    outsideLayer = cellOutside != null && cellOutside[cell];
                } else {
                    var wx = px + bx * tileScale;
                    var wz = pz + bz * tileScale;

                    var cx = Math.floorDiv(wx, 16);
                    var cz = Math.floorDiv(wz, 16);

                    var localX = Math.floorMod(wx, 16);
                    var localZ = Math.floorMod(wz, 16);

                    // Blocks outside the WG layer region are drawn from the normal surface chunk
                    outsideLayer = layer != null && !NMinimap.getInstance().getWorldGuardManager()
                            .isInsideLayer(new Location(world, wx, layer.renderFromY(), wz), layer);

                    var chunk = new ChunkEntry(worldName, cx, cz, outsideLayer ? null : layer);
                    tile = chunkManager.getOrRenderChunk(chunk);

                    chunkManager.getLastChunkUse().put(chunk, System.currentTimeMillis());

                    indexXX = Math.floorDiv(localX, tileScale);
                    indexZZ = Math.floorDiv(localZ, tileScale);
                }

                int layerIndex = 0;
                float aboveDarken = 0f;
                if (underground && !outsideLayer) {
                    if (useConnected) {
                        layerIndex = connectedLayers[cell];
                        if (layerIndex < 0) {
                            // Disconnected cave or solid rock: never reveal hidden upper caves; show only the darkened surface
                            layerIndex = 0;
                            if (tile.topY(0, tileScale, indexXX, indexZZ, chunkSize) == LayerData.SKY) {
                                int floorY = tile.floorY(0, tileScale, indexXX, indexZZ, chunkSize);
                                aboveDarken = aboveLayerDarken(Math.max(0, floorY - playerY));
                            } else {
                                aboveDarken = Config.multiLayerDarkenMax;
                            }
                        }
                    } else {
                        layerIndex = tile.containingIndex(tileScale, indexXX, indexZZ, chunkSize, playerY);
                        if (layerIndex < 0) {
                            // Inside solid blocks: show the floor above, dimmed if it's hidden above the player's ceiling
                            layerIndex = tile.aboveIndex(tileScale, indexXX, indexZZ, chunkSize, playerY);
                            if (layerIndex >= 0) {
                                int floorY = tile.floorY(layerIndex, tileScale, indexXX, indexZZ, chunkSize);
                                if (floorY > cavity.topY())
                                    aboveDarken = aboveLayerDarken(floorY - playerY);
                            } else {
                                layerIndex = 0;
                            }
                        }
                    }
                }

                int drawY = tile.drawY(layerIndex, tileScale, indexXX, indexZZ, chunkSize);
                if (gz >= 0) {
                    var color = tile.colorAt(layerIndex, tileScale, indexXX, indexZZ, chunkSize);
                    color = ColorUtil.hillshadeRgb(color, drawY, northY, tileScale, (indexXX + indexZZ) & 1);
                    if (aboveDarken > 0f)
                        color = ColorUtil.darkenRgb(color, aboveDarken);
                    if (outsideLayer)
                        color = ColorUtil.darkenRgb(color, layer.darken());

                    if (cellPx == 1) {
                        pixels[gx + (gz * mapSize)] = color;
                    } else {
                        int baseX = origin + bx * cellPx;
                        int baseZ = origin + bz * cellPx;
                        int x0 = Math.max(0, baseX);
                        int z0 = Math.max(0, baseZ);
                        int x1 = Math.min(mapSize, baseX + cellPx);
                        int z1 = Math.min(mapSize, baseZ + cellPx);
                        for (int py = z0; py < z1; py++) {
                            int row = py * mapSize;
                            for (int pxPos = x0; pxPos < x1; pxPos++) {
                                pixels[row + pxPos] = color;
                            }
                        }
                    }
                }
                northY = drawY;
            }
        }
        var event = new AsyncMapRenderEvent(this, canvas, px, pz, mapScale);
        try {
            Bukkit.getPluginManager().callEvent(event);
        } finally {
            canvas.disposeGraphics();
        }

        return canvas;
    }

    private static float aboveLayerDarken(int heightAbove) {
        float min = Config.multiLayerDarkenMin;
        float max = Config.multiLayerDarkenMax;
        if (min == max || Config.multiLayerDarkenDistance <= 0)
            return max;
        float t = Math.min(1f, Math.max(0f, heightAbove / (float) Config.multiLayerDarkenDistance));
        if (!Config.rgbMode)
            t = Math.round(t * 16f) / 16f;
        return min + (max - min) * t;
    }

    /**
     * Flood-fills open layers connected to the player's cavity across the visible minimap grid.
     * Returns per-cell layer index, or {@code -1} for cells not connected to the player's open space.
     */
    private static int[] computeConnectedLayers(ChunkTile[] cellTiles, byte[] cellIdxX, byte[] cellIdxZ,
                                                boolean[] cellOutside, int gridW, int gridH, int startX, int startGy,
                                                int scale, int chunkSize, int cellPx, int playerY, PlayerCavity cavity,
                                                int maxLayerCount) {
        int cellCount = gridW * gridH;
        int[] connectedLayer = new int[cellCount];
        Arrays.fill(connectedLayer, -1);

        boolean[] visited = new boolean[cellCount * maxLayerCount];
        int[] queue = new int[Math.min(cellCount * maxLayerCount, Math.max(256, cellCount))];
        int head = 0, tail = 0;

        final int minOverlap = Config.multiLayerConnectedMinOverlap;
        final int maxYDiff = Config.multiLayerConnectedMaxYDiff;
        final int maxDistance = Config.multiLayerConnectedMaxDistance > 0
                ? Math.max(1, (Config.multiLayerConnectedMaxDistance + cellPx - 1) / cellPx)
                : 0;

        int startCell = startX + startGy * gridW;

        // 1. Prefer an exact playerY match at the player's own cell
        tail = seedContainingCell(startCell, cellTiles, cellIdxX, cellIdxZ, cellOutside,
                scale, chunkSize, playerY, maxLayerCount, visited, connectedLayer, queue, tail);
        // 2. If the player's column is missing the layer at playerY (e.g. max-layers cutoff or hugging a wall),
        //    seed from adjacent cells containing playerY before falling back to cavity overlap
        if (tail == 0) {
            for (var dir : NEIGHBOURS) {
                int nx = startX + dir[0];
                int ngy = startGy + dir[1];
                if (nx >= 0 && nx < gridW && ngy >= 0 && ngy < gridH) {
                    tail = seedContainingCell(nx + ngy * gridW, cellTiles, cellIdxX, cellIdxZ, cellOutside,
                            scale, chunkSize, playerY, maxLayerCount, visited, connectedLayer, queue, tail);
                }
            }
        }
        // 3. Final fallback (e.g. scale > 1 representative shift): match cavity overlap within maxYDiff
        if (tail == 0) {
            tail = seedOverlappingCell(startCell, cellTiles, cellIdxX, cellIdxZ, cellOutside,
                    scale, chunkSize, playerY, cavity, maxYDiff, maxLayerCount, visited, connectedLayer, queue, tail);
            if (tail == 0) {
                for (var dir : NEIGHBOURS) {
                    int nx = startX + dir[0];
                    int ngy = startGy + dir[1];
                    if (nx >= 0 && nx < gridW && ngy >= 0 && ngy < gridH) {
                        tail = seedOverlappingCell(nx + ngy * gridW, cellTiles, cellIdxX, cellIdxZ, cellOutside,
                                scale, chunkSize, playerY, cavity, maxYDiff, maxLayerCount, visited, connectedLayer, queue, tail);
                    }
                }
            }
        }

        int dist = 0;
        int levelEnd = tail;
        while (head < tail) {
            if (head == levelEnd) {
                dist++;
                if (maxDistance > 0 && dist >= maxDistance)
                    break;
                levelEnd = tail;
            }

            int state = queue[head++];
            int cell = state / maxLayerCount;
            int curLayer = state % maxLayerCount;
            int cx = cell % gridW;
            int cgy = cell / gridW;

            var curTile = cellTiles[cell];
            int curIdxX = cellIdxX[cell];
            int curIdxZ = cellIdxZ[cell];
            int curFloor = curTile.floorY(curLayer, scale, curIdxX, curIdxZ, chunkSize);
            if (curFloor == LayerData.NO_LAYER)
                continue;
            int curTop = curTile.topY(curLayer, scale, curIdxX, curIdxZ, chunkSize);

            for (var dir : NEIGHBOURS) {
                int nx = cx + dir[0];
                int ngy = cgy + dir[1];
                if (nx < 0 || nx >= gridW || ngy < 0 || ngy >= gridH)
                    continue;
                int nextCell = nx + ngy * gridW;
                if (cellOutside != null && cellOutside[nextCell])
                    continue;

                var nextTile = cellTiles[nextCell];
                int nextIdxX = cellIdxX[nextCell];
                int nextIdxZ = cellIdxZ[nextCell];
                int layerCount = nextTile.layerCount();
                int baseState = nextCell * maxLayerCount;

                for (int nextLayer = 0; nextLayer < layerCount; nextLayer++) {
                    int nextState = baseState + nextLayer;
                    if (visited[nextState])
                        continue;

                    int nextFloor = nextTile.floorY(nextLayer, scale, nextIdxX, nextIdxZ, chunkSize);
                    if (nextFloor == LayerData.NO_LAYER)
                        continue;
                    int nextTop = nextTile.topY(nextLayer, scale, nextIdxX, nextIdxZ, chunkSize);

                    // Don't climb out of a cave mouth onto sky terrain above the player's cave ceiling
                    if (nextTop == LayerData.SKY && nextFloor > cavity.topY())
                        continue;

                    int yDiff = playerY < nextFloor ? nextFloor - playerY
                            : (playerY > nextTop ? playerY - nextTop : 0);
                    if (yDiff > maxYDiff)
                        continue;

                    int overlapBottom = Math.max(curFloor, nextFloor) + 1;
                    int overlapTop = Math.min(curTop, nextTop);
                    if (overlapTop - overlapBottom + 1 < minOverlap)
                        continue;

                    visited[nextState] = true;
                    if (connectedLayer[nextCell] < 0)
                        connectedLayer[nextCell] = nextLayer;
                    if (tail == queue.length)
                        queue = Arrays.copyOf(queue, queue.length * 2);
                    queue[tail++] = nextState;
                }
            }
        }

        return connectedLayer;
    }

    private static int seedContainingCell(int cell, ChunkTile[] cellTiles, byte[] cellIdxX, byte[] cellIdxZ,
                                          boolean[] cellOutside, int scale, int chunkSize, int playerY,
                                          int maxLayerCount, boolean[] visited, int[] connectedLayer,
                                          int[] queue, int tail) {
        if (cellOutside != null && cellOutside[cell])
            return tail;

        int layerIdx = cellTiles[cell].containingIndex(scale, cellIdxX[cell], cellIdxZ[cell], chunkSize, playerY);
        return enqueueSeed(cell, layerIdx, maxLayerCount, visited, connectedLayer, queue, tail);
    }

    private static int seedOverlappingCell(int cell, ChunkTile[] cellTiles, byte[] cellIdxX, byte[] cellIdxZ,
                                           boolean[] cellOutside, int scale, int chunkSize, int playerY,
                                           PlayerCavity cavity, int maxYDiff, int maxLayerCount, boolean[] visited,
                                           int[] connectedLayer, int[] queue, int tail) {
        if (cellOutside != null && cellOutside[cell])
            return tail;

        var tile = cellTiles[cell];
        int idxX = cellIdxX[cell];
        int idxZ = cellIdxZ[cell];
        int layerIdx = -1;
        int bestOverlap = 0;
        int layerCount = tile.layerCount();
        for (int i = 0; i < layerCount; i++) {
            int floorY = tile.floorY(i, scale, idxX, idxZ, chunkSize);
            if (floorY == LayerData.NO_LAYER)
                continue;
            int topY = tile.topY(i, scale, idxX, idxZ, chunkSize);
            if (topY == LayerData.SKY && floorY > cavity.topY())
                continue;
            int yDiff = playerY < floorY ? floorY - playerY
                    : (playerY > topY ? playerY - topY : 0);
            if (yDiff > maxYDiff)
                continue;
            int overlap = Math.min(topY, cavity.topY()) - Math.max(floorY, cavity.floorY());
            if (overlap > bestOverlap) {
                bestOverlap = overlap;
                layerIdx = i;
            }
        }
        return enqueueSeed(cell, layerIdx, maxLayerCount, visited, connectedLayer, queue, tail);
    }

    private static int enqueueSeed(int cell, int layerIdx, int maxLayerCount, boolean[] visited,
                                   int[] connectedLayer, int[] queue, int tail) {
        if (layerIdx < 0)
            return tail;

        int state = cell * maxLayerCount + layerIdx;
        if (!visited[state]) {
            visited[state] = true;
            if (connectedLayer[cell] < 0)
                connectedLayer[cell] = layerIdx;
            if (tail < queue.length)
                queue[tail++] = state;
        }
        return tail;
    }

    private Component prepareMarkers() {

        var builder = Component.text();
        var markerManager = NMinimap.getInstance().getMarkerManager();
        var event = new AsyncMarkerRenderEvent(this);
        Bukkit.getPluginManager().callEvent(event);

        for (var marker : event.getMarkers()) {

            var pos = marker.getPositionOnMap(this);
            var markerX = pos[0];
            var markerZ = pos[1];
            var rotation = pos[2];

            if (
                    (isRound && NumberConversions.square(markerX) + NumberConversions.square(markerZ) < NumberConversions.square(Config.mapPixelSize))
                            ||
                            (!isRound && Math.abs(markerX) < Config.mapPixelSize && Math.abs(markerZ) < Config.mapPixelSize)) {
                var icon = markerManager.getMarkerIcon(marker.getIcon(), isRight, isRound);
                if (icon == null)
                    continue;
                builder.append(Component.text(icon).font(ResourcepackManager.FONT)
                        .color(
                                isRound ?
                                        TextColor.color(markerX - 128, markerZ - 128, rotation)//
                                        :
                                        TextColor.color(markerX + Config.mapPixelSize + 2, markerZ + Config.mapPixelSize + 2, rotation)));
            }
        }

        appendFrame(builder);

        return builder.asComponent();
    }

    private void appendFrame(TextComponent.Builder builder) {
        if (frame == null)
            return;

        var definition = NMinimap.getInstance().getFrameManager().getFrame(frame);
        if (definition == null)
            return;

        var layers = definition.layers(isRound);

        //Layers are shared between players, so they are only handed to listeners as copies
        if (AsyncFrameRenderEvent.getHandlerList().getRegisteredListeners().length == 0) {
            for (var i = 0; i < layers.size(); i++)
                appendLayer(builder, layers.get(i));
            return;
        }

        var copies = new ArrayList<FrameLayer>(layers.size());
        for (var i = 0; i < layers.size(); i++)
            copies.add(layers.get(i).copy());

        var event = new AsyncFrameRenderEvent(this, copies);
        Bukkit.getPluginManager().callEvent(event);

        for (var layer : event.getLayers())
            if (layer != null)
                appendLayer(builder, layer);
    }

    private void appendLayer(TextComponent.Builder builder, FrameLayer layer) {
        builder.append(Component.text(layer.symbol(isRight)).font(ResourcepackManager.FONT)
                .color(TextColor.color(layer.getZIndex(), 0, layer.rotationChannel())));
    }

    public void setEnabled(boolean enabled) {
        this.isBedrockPlayer = NMinimap.getInstance().getGeyserManager().isBedrockPlayer(player);
        if (this.isBedrockPlayer && !Permission.bedrock_bypass.has(player)) {
            enabled = false;
        }
        this.enabled = enabled;

        respawnEntities(false);
        handleModMinimap();
        saveAsync();
    }

    public void handleModMinimap() {
        if (Config.disableModMapActivated || Config.disableModMapAlways) {
            var mods = NMinimap.getInstance().getModCompatibilityManager();
            if (enabled || Config.disableModMapAlways)
                mods.disableModMinimap(player);
            else
                mods.resetModMinimap(player);
        }
    }

    public void saveAsync() {
        NMinimap.getInstance().getDatabaseManager().getPlayersTable().update().replace(this);
    }

    public Player getPlayer() {
        return player;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isBedrockPlayer() {
        return isBedrockPlayer;
    }

    public void setPlayer(Player player) {
        this.player = player;
        this.id = player.getUniqueId().toString();
        this.name = player.getName();
    }

    @Override
    public void onSerialize() {
        this.intScale = (this.scale != null ? this.scale : MapScale.CLOSE).dbValue();
    }

    @Override
    public void onDeserialize() {
        this.scale = MapScale.fromDbValue(this.intScale);
    }

    public MapScale getScale() {
        var current = this.scale;
        return current != null ? current : MapScale.CLOSE;
    }

    public void setScale(MapScale scale) {
        var resolved = scale != null ? scale : MapScale.CLOSE;
        this.scale = resolved;
        this.intScale = resolved.dbValue();
        saveAsync();
    }

    public void setScale(int scale) {
        setScale(MapScale.fromFactorOrDefault(scale, MapScale.CLOSE));
    }

    public void setScale(double scale) {
        setScale(MapScale.fromFactorOrDefault(scale, MapScale.CLOSE));
    }

    /**
     * Open space the player is in, from their own column at scale 1. Falls back to the neighbouring columns, then to
     * the last frame (also while the player's tile isn't rendered yet), then to an enclosed space at the player's Y.
     */
    private PlayerCavity findPlayerCavity(ChunkManager chunkManager, String worldName, int px, int py, int pz,
                                          UndergroundLayer layer) {
        PlayerCavity cavity = null;
        var tile = chunkManager.getOrRenderChunk(new ChunkEntry(worldName, Math.floorDiv(px, 16), Math.floorDiv(pz, 16), layer));
        if (tile != chunkManager.getEmptyTile()) {
            cavity = cavityAt(chunkManager, worldName, px, py, pz, layer);
            for (var i = 0; cavity == null && i < NEIGHBOURS.length; i++)
                cavity = cavityAt(chunkManager, worldName, px + NEIGHBOURS[i][0], py, pz + NEIGHBOURS[i][1], layer);
        }

        var last = lastCavity;
        if (cavity == null && last != null && last.world().equals(worldName))
            return last;
        if (cavity == null)
            return new PlayerCavity(worldName, py, py + 1);

        lastCavity = cavity;
        return cavity;
    }

    private static PlayerCavity cavityAt(ChunkManager chunkManager, String worldName, int x, int y, int z,
                                         UndergroundLayer layer) {
        var tile = chunkManager.getOrRenderChunk(new ChunkEntry(worldName, Math.floorDiv(x, 16), Math.floorDiv(z, 16), layer));
        var localX = Math.floorMod(x, 16);
        var localZ = Math.floorMod(z, 16);
        int layerIndex = tile.containingIndex(1, localX, localZ, 16, y);
        if (layerIndex < 0)
            return null;
        return new PlayerCavity(worldName, tile.floorY(layerIndex, 1, localX, localZ, 16),
                tile.topY(layerIndex, 1, localX, localZ, 16));
    }

    /** {@code topY} is {@link LayerData#SKY} when nothing solid is above the player. */
    private record PlayerCavity(String world, int floorY, int topY) {

        boolean sky() {
            return topY == LayerData.SKY;
        }
    }

    public boolean isRight() {
        return isRight;
    }

    public void setRight(boolean right) {
        isRight = right;
        saveAsync();
    }

    public boolean isRound() {
        return isRound;
    }

    public void setRound(boolean round) {
        isRound = round;
        saveAsync();
    }

    public boolean isRadarEnabled() {
        return radarEnabled;
    }

    public void setRadarEnabled(boolean radarEnabled) {
        this.radarEnabled = radarEnabled;
        saveAsync();
    }

    public String getFrame() {
        return frame;
    }

    public void setFrame(String frame) {
        this.frame = frame;
        saveAsync();
    }

    public int getUiScale() {
        return uiScale;
    }

    public String getUiScaleLabel() {
        return uiScale == 0 ? "auto" : String.valueOf(uiScale);
    }

    public void setUiScale(int uiScale) {
        this.uiScale = Math.max(0, Math.min(16, uiScale));
        Arrays.fill(lastSentMapHashes, 0);
        lastSentMarkersHash = 0;
        saveAsync();
    }

    public void setActiveLayer(su.nezushin.nminimap.util.config.UndergroundLayer layer) {
        this.activeLayer = layer;
    }

    public su.nezushin.nminimap.util.config.UndergroundLayer getActiveLayer() {
        return this.activeLayer;
    }


}
