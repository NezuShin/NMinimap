package su.nezushin.nminimap.api.events;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import su.nezushin.nminimap.api.MapCanvas;
import su.nezushin.nminimap.api.MapScale;
import su.nezushin.nminimap.player.NMapPlayer;

public class AsyncMapRenderEvent extends Event {
    private static final HandlerList handlerList = new HandlerList();

    private final NMapPlayer player;
    private final MapCanvas canvas;
    private final int centerWorldX;
    private final int centerWorldZ;
    private final MapScale scale;

    public AsyncMapRenderEvent(NMapPlayer player, MapCanvas canvas, int centerWorldX, int centerWorldZ, MapScale scale) {
        super(true);
        this.player = player;
        this.canvas = canvas;
        this.centerWorldX = centerWorldX;
        this.centerWorldZ = centerWorldZ;
        this.scale = scale;
    }

    public NMapPlayer getPlayer() {
        return player;
    }

    public MapCanvas getCanvas() {
        return canvas;
    }

    public MapScale getScale() {
        return scale;
    }

    /** Converts a world block X coordinate to the corresponding canvas X pixel (may be outside canvas bounds). */
    public int worldToCanvasX(int worldX) {
        int cellPx = scale.pixelsPerCell();
        return (canvas.getCenterX() - (cellPx - 1)) + Math.floorDiv(worldX - centerWorldX, scale.tileScale()) * cellPx;
    }

    /** Converts a world block Z coordinate to the corresponding canvas Y pixel (may be outside canvas bounds). */
    public int worldToCanvasY(int worldZ) {
        int cellPx = scale.pixelsPerCell();
        return (canvas.getCenterY() - (cellPx - 1)) + Math.floorDiv(worldZ - centerWorldZ, scale.tileScale()) * cellPx;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return handlerList;
    }

    public static HandlerList getHandlerList() {
        return handlerList;
    }
}
