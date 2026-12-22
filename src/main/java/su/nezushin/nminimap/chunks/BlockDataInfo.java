package su.nezushin.nminimap.chunks;

/**
 * One open space (layer) of a column and the block drawn for it.
 *
 * @param rgb    24-bit RGB color ({@code 0x00RRGGBB}) of the drawn block
 * @param drawY  Y of the drawn block (color + hillshade)
 * @param floorY Y of the solid block the space rests on
 * @param topY   highest passable Y of the space, or {@link LayerData#SKY} when nothing solid is above it
 */
public record BlockDataInfo(int rgb, int drawY, int waterDepth, int floorY, int topY) {

}
