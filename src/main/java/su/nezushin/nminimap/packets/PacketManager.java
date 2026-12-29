package su.nezushin.nminimap.packets;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPassengers;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.packets.encoding.MapPacketData;
import su.nezushin.nminimap.packets.hooks.EntityHook;
import su.nezushin.nminimap.packets.hooks.PassengerHook;
import su.nezushin.nminimap.packets.hooks.impl.PacketEventsEntityHook;
import su.nezushin.nminimap.packets.hooks.impl.PacketEventsPassengerHook;
import su.nezushin.nminimap.packets.hooks.impl.PassengerAPIPassengerHook;
import su.nezushin.nminimap.util.ChunkLoadingUtil;
import su.nezushin.nminimap.util.SchedulerUtil;
import su.nezushin.nminimap.util.SpigotEntityIdUtil;
import su.nezushin.nminimap.util.config.Config;
import su.nezushin.nminimap.util.VanillaMapUtil;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class PacketManager {

    // Ticks to wait after the last burning arrow flew near a player before re-spawning their item frames
    private static final long ITEM_FRAME_REFRESH_DELAY = 5;

    // Ticks to wait after RESPAWN packet is sent before re-spawning fake entities
    private static final long RESPAWN_ENTITY_DELAY = 2;

    private EntityHook entityHook;

    private PassengerHook passengerHook;

    private boolean mergePassengers;

    private PacketListenerCommon packetListener;


    private int markerEntityId, facingMarkerEntityId;

    private int mapId;
    private int mapCount;

    private int[] upItemFrameEntityIds = new int[0];
    private int[] downItemFrameEntityIds = new int[0];
    private int[] facingItemFrameEntityIds = new int[0];
    private int[] passengerEntityIds = new int[0];
    private int[] allEntityIds = new int[0];

    private ItemStack[] mapItems = new ItemStack[0];

    private final Set<Player> trackedPlayers = ConcurrentHashMap.newKeySet();

    // Player -> tick when their item frames should be re-spawned
    private final Map<Player, Long> itemFrameRefreshTicks = new ConcurrentHashMap<>();

    private final AtomicLong currentTick = new AtomicLong();


    public PacketManager() {
        if (Bukkit.getPluginManager().getPlugin("packetevents") != null) {
            this.entityHook = new PacketEventsEntityHook();
            this.passengerHook = new PacketEventsPassengerHook();
            this.mergePassengers = true;
        }

        if (Bukkit.getPluginManager().getPlugin("PassengerAPI") != null) {
            this.passengerHook = new PassengerAPIPassengerHook();
            this.mergePassengers = false;
        }

        if (!isReady())
            return;


        this.mapId = Config.mapId;
        this.mapCount = Config.getRequiredMapCount();
        this.packetListener = registerPacketListener();


        SchedulerUtil.getScheduler().sync(() -> {
                    this.markerEntityId = SpigotEntityIdUtil.nextEntityId();
                    this.facingMarkerEntityId = SpigotEntityIdUtil.nextEntityId();

                    this.upItemFrameEntityIds = new int[mapCount];
                    this.downItemFrameEntityIds = new int[mapCount];
                    this.facingItemFrameEntityIds = new int[mapCount];
                    this.mapItems = new ItemStack[mapCount];
                    this.passengerEntityIds = new int[mapCount * 2 + 1];
                    this.allEntityIds = new int[mapCount * 3 + 2];

                    int pIdx = 0;
                    int aIdx = 0;
                    for (int i = 0; i < mapCount; i++) {
                        int upId = SpigotEntityIdUtil.nextEntityId();
                        int downId = SpigotEntityIdUtil.nextEntityId();
                        int facingId = SpigotEntityIdUtil.nextEntityId();

                        upItemFrameEntityIds[i] = upId;
                        downItemFrameEntityIds[i] = downId;
                        facingItemFrameEntityIds[i] = facingId;
                        mapItems[i] = VanillaMapUtil.createItem(mapId + i);

                        passengerEntityIds[pIdx++] = upId;
                        passengerEntityIds[pIdx++] = downId;

                        allEntityIds[aIdx++] = upId;
                        allEntityIds[aIdx++] = downId;
                        allEntityIds[aIdx++] = facingId;
                    }
                    passengerEntityIds[pIdx] = markerEntityId;
                    allEntityIds[aIdx++] = markerEntityId;
                    allEntityIds[aIdx] = facingMarkerEntityId;


                    SchedulerUtil.getScheduler().async(this::tickTrackedPlayers, 1, 1);

                    if (!ChunkLoadingUtil.isPaper())
                        NMinimap.getInstance().getPlayersWithMap().forEach(i -> i.respawnEntities(true));
                });
    }

    private PacketListenerCommon registerPacketListener() {
        return PacketEvents.getAPI().getEventManager().registerListener(new PacketListenerAbstract(PacketListenerPriority.HIGH) {
            @Override
            public void onPacketSend(PacketSendEvent event) {
                if (event.isCancelled())
                    return;

                var type = event.getPacketType();
                if (type == PacketType.Play.Server.RESPAWN) {
                    if (!(event.getPlayer() instanceof Player player))
                        return;

                    var mapPlayer = NMinimap.getInstance().getPlayersWithMap().stream()
                            .filter(i -> i.getPlayer().equals(player))
                            .findFirst()
                            .orElse(null);
                    if (mapPlayer == null)
                        return;

                    long generation = mapPlayer.onClientRespawn();

                    event.getTasksAfterSend().add(() -> SchedulerUtil.getScheduler().async(() -> {
                        if (!player.isOnline())
                            return;
                        if (NMinimap.getInstance().getPlayersWithMap().contains(mapPlayer))
                            mapPlayer.finishClientRespawn(generation);
                    }, RESPAWN_ENTITY_DELAY));
                } else if (type == PacketType.Play.Server.SET_PASSENGERS) {
                    if (!mergePassengers || passengerEntityIds.length == 0)
                        return;
                    if (!(event.getPlayer() instanceof Player player) || !trackedPlayers.contains(player))
                        return;

                    var wrapper = new WrapperPlayServerSetPassengers(event);
                    if (wrapper.getEntityId() != player.getEntityId())
                        return;

                    int[] existing = wrapper.getPassengers();
                    int missing = 0;
                    for (int id : passengerEntityIds) {
                        if (!containsEntityId(existing, id))
                            missing++;
                    }
                    if (missing == 0)
                        return;

                    int[] merged = Arrays.copyOf(existing, existing.length + missing);
                    int idx = existing.length;
                    for (int id : passengerEntityIds) {
                        if (!containsEntityId(existing, id))
                            merged[idx++] = id;
                    }
                    wrapper.setPassengers(merged);
                    event.markForReEncode(true);
                }
            }
        });
    }

    private static boolean containsEntityId(int[] ids, int target) {
        for (int id : ids) {
            if (id == target)
                return true;
        }
        return false;
    }

    public void shutdown() {
        if (packetListener != null && PacketEvents.getAPI() != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            packetListener = null;
        }
    }

    public boolean isReady() {
        return this.entityHook != null && this.passengerHook != null;
    }


    /**
     * Spawn item frames and marker for player
     *
     * @param p Player
     */
    public void spawnEntities(Player p) {
        if (mapItems.length == 0)
            return;

        if (trackedPlayers.contains(p) && allEntityIds.length > 0)
            entityHook.removeEntities(p, allEntityIds);

        for (int i = 0; i < mapItems.length; i++) {
            entityHook.spawnItemFrame(p, upItemFrameEntityIds[i], mapItems[i], false);
            entityHook.spawnItemFrame(p, downItemFrameEntityIds[i], mapItems[i], true);
            entityHook.spawnItemFrame(p, facingItemFrameEntityIds[i], mapItems[i], true);
        }

        entityHook.spawnMarker(p, markerEntityId);
        entityHook.spawnMarker(p, facingMarkerEntityId);

        trackedPlayers.add(p);
        passengerHook.updatePassengers(p, passengerEntityIds);
    }

    /**
     * Re-spawn item frames for player a few ticks later. Spawning with the same id replaces the client-side entity,
     * which is the only way to put out fire that a client-side arrow hit set on it.
     * Repeated calls push the re-spawn back, so it happens once the arrow is gone.
     *
     * @param p Player
     */
    public void requestItemFrameRefresh(Player p) {
        if (trackedPlayers.contains(p))
            itemFrameRefreshTicks.put(p, currentTick.get() + ITEM_FRAME_REFRESH_DELAY);
    }

    private void respawnItemFrames(Player p) {
        if (mapItems.length == 0)
            return;

        for (int i = 0; i < mapItems.length; i++) {
            entityHook.spawnItemFrame(p, upItemFrameEntityIds[i], mapItems[i], false);
            entityHook.spawnItemFrame(p, downItemFrameEntityIds[i], mapItems[i], true);
            entityHook.spawnItemFrame(p, facingItemFrameEntityIds[i], mapItems[i], true);
        }

        // New frames are not riding the player yet
        passengerHook.updatePassengers(p, passengerEntityIds);
    }

    /**
     * Update map data for player
     *
     * @param p
     * @param mapData
     */
    public void sendMapData(Player p, byte[] mapData) {
        entityHook.sendMapData(p, mapId, 0, mapData);
    }

    /**
     * Update a single map slot (trimmed sub-rectangle starting at 0,0) for player.
     */
    public void sendMapData(Player p, MapPacketData packet) {
        if (packet.slot() < 0 || packet.slot() >= mapCount)
            return;
        entityHook.sendMapData(p, mapId + packet.slot(), 0, packet.width(), packet.height(), packet.data());
    }


    /**
     * Update markers component for player
     *
     * @param p
     * @param markers
     */
    public void sendMarkerData(Player p, Component markers) {
        sendMarkerData(p, markers, 0);
    }

    public void sendMarkerData(Player p, Component markers, int uiScale) {
        entityHook.sendMarkerData(p, markerEntityId, markers, uiScale);
        entityHook.sendMarkerData(p, facingMarkerEntityId, markers, uiScale);
    }

    /**
     * Stop tracking player without sending destroy packets (used when client already wiped entities on RESPAWN).
     */
    public void untrackPlayer(Player p) {
        this.trackedPlayers.remove(p);
        this.itemFrameRefreshTicks.remove(p);
    }

    /**
     * Remove item frames and marker for player
     *
     * @param p Player
     */
    public void removeEntities(Player p) {
        this.trackedPlayers.remove(p);
        this.itemFrameRefreshTicks.remove(p);
        if (allEntityIds.length > 0)
            entityHook.removeEntities(p, allEntityIds);
    }


    private void tickTrackedPlayers() {
        var tick = currentTick.incrementAndGet();

        for (var p : trackedPlayers) {
            var refreshTick = itemFrameRefreshTicks.get(p);
            // remove(key, value) keeps a newer request made in the meantime
            if (refreshTick != null && refreshTick <= tick && itemFrameRefreshTicks.remove(p, refreshTick))
                respawnItemFrames(p);

            for (int facingId : facingItemFrameEntityIds)
                entityHook.teleportItemFrame(p, facingId);
            entityHook.teleportMarker(p, facingMarkerEntityId);
        }
    }


}
