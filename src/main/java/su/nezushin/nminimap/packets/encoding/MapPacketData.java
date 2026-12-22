package su.nezushin.nminimap.packets.encoding;

/**
 * Encoded sub-rectangle patch (starting at {@code (0, 0)}) for one Minecraft map slot ({@code 0..3}).
 */
public record MapPacketData(int slot, int width, int height, byte[] data) {
}
