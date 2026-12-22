package su.nezushin.nminimap.chunks;

/**
 * One open space (layer) of a column and the block drawn for it.
 *
 * @param rgb        24-bit RGB color ({@code 0x00RRGGBB}) of the drawn block (or water surface)
 * @param bottomRgb  24-bit RGB color of the seabed block beneath water (equals {@code rgb} when not water)
 * @param drawY      Y of the drawn block (color + hillshade)
 * @param bottomY    Y of the seabed block beneath water (equals {@code drawY} when not water)
 * @param waterDepth depth of the water column in blocks (0 when not water)
 * @param floorY     Y of the solid block the space rests on
 * @param topY       highest passable Y of the space, or {@link LayerData#SKY} when nothing solid is above it
 */
public record BlockDataInfo(int rgb, int bottomRgb, int drawY, int bottomY, int waterDepth, int floorY, int topY) {

}
