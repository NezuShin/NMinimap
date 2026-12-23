package su.nezushin.nminimap.packets.encoding;

import su.nezushin.nminimap.api.MapCanvas;

import java.util.List;

/**
 * Encodes a {@link MapCanvas} into one or more Minecraft map texture patches ready to send via map packets.
 */
public interface MapEncoder {

    byte MAGIC_0 = 18; // 0xFF0000
    byte MAGIC_1 = 4;  // 0x597D27
    byte MAGIC_2 = 49; // 0x3737DC

    static byte styleMetaByte(boolean isRight, boolean isRound) {
        return (byte) (isRight ? (isRound ? 29 : -127) : (isRound ? 67 : 17));
    }

    default List<MapPacketData> encode(MapCanvas canvas, boolean isRight, boolean isRound) {
        return encode(canvas, isRight, isRound, 0);
    }

    List<MapPacketData> encode(MapCanvas canvas, boolean isRight, boolean isRound, int uiScale);
}
