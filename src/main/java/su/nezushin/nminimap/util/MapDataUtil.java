package su.nezushin.nminimap.util;

import su.nezushin.nminimap.chunks.ChunkTile;
import su.nezushin.nminimap.chunks.LayerData;
import su.nezushin.nminimap.chunks.TileBakeSettings;
import su.nezushin.nminimap.util.config.WaterRenderingSettings;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MapDataUtil {

    /** First bytes of every file written by the current format. */
    public static final byte[] MAGIC = {'N', 'M', 'a', 'p'};

    /** Version byte that follows {@link #MAGIC}. Bumped when the payload layout or bake semantics change. */
    public static final int CACHE_VERSION = 5;

    private static final int[] SCALES = {1, 2, 4, 8};

    private static int[] prepareEmptyMapForScale(int size) {
        return new int[size * size];
    }

    private static short[] prepareEmptyHeightsForScale(int size) {
        var arr = new short[size * size];
        Arrays.fill(arr, LayerData.NO_LAYER);
        return arr;
    }

    public static Map<Integer, int[]> prepareEmptyScales() {
        Map<Integer, int[]> scales = new HashMap<>();
        scales.put(1, prepareEmptyMapForScale(16));
        scales.put(2, prepareEmptyMapForScale(8));
        scales.put(4, prepareEmptyMapForScale(4));
        scales.put(8, prepareEmptyMapForScale(2));
        return scales;
    }

    public static Map<Integer, short[]> prepareEmptyHeights() {
        Map<Integer, short[]> heights = new HashMap<>();
        heights.put(1, prepareEmptyHeightsForScale(16));
        heights.put(2, prepareEmptyHeightsForScale(8));
        heights.put(4, prepareEmptyHeightsForScale(4));
        heights.put(8, prepareEmptyHeightsForScale(2));
        return heights;
    }

    public static ChunkTile prepareEmptyTile() {
        return new ChunkTile(List.of(new LayerData(prepareEmptyScales(), prepareEmptyHeights(), prepareEmptyHeights(),
                prepareEmptyHeights())));
    }

    private static byte[] loadMapForScale(int size, InputStream is) throws IOException {
        var arr = new byte[size * size];
        int got = 0;
        while (got < arr.length) {
            int read = is.read(arr, got, arr.length - got);
            if (read < 0) {
                throw new IOException("Failed to read chunk data (" + got + " instead of " + arr.length + ")");
            }
            got += read;
        }
        return arr;
    }

    private static short[] loadHeightsForScale(int size, DataInputStream in) throws IOException {
        short[] arr = new short[size * size];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = in.readShort();
        }
        return arr;
    }

    /** Master cache: four raw color grids and nothing else. */
    public static Map<Integer, byte[]> readMap(InputStream is) throws IOException {
        Map<Integer, byte[]> scales = new HashMap<>();
        scales.put(1, loadMapForScale(16, is));
        scales.put(2, loadMapForScale(8, is));
        scales.put(4, loadMapForScale(4, is));
        scales.put(8, loadMapForScale(2, is));
        return scales;
    }

    private static int[] loadRgbForScale(int size, DataInputStream in) throws IOException {
        int[] arr = new int[size * size];
        for (int i = 0; i < arr.length; i++) {
            arr[i] = in.readInt();
        }
        return arr;
    }

    private static Map<Integer, int[]> readScales(DataInputStream in) throws IOException {
        Map<Integer, int[]> scales = new HashMap<>();
        scales.put(1, loadRgbForScale(16, in));
        scales.put(2, loadRgbForScale(8, in));
        scales.put(4, loadRgbForScale(4, in));
        scales.put(8, loadRgbForScale(2, in));
        return scales;
    }

    private static Map<Integer, short[]> readHeights(DataInputStream in) throws IOException {
        Map<Integer, short[]> heights = new HashMap<>();
        heights.put(1, loadHeightsForScale(16, in));
        heights.put(2, loadHeightsForScale(8, in));
        heights.put(4, loadHeightsForScale(4, in));
        heights.put(8, loadHeightsForScale(2, in));
        return heights;
    }

    private static void writeScales(Map<Integer, int[]> scales, DataOutputStream out) throws IOException {
        for (int scale : SCALES) {
            int[] grid = scales.get(scale);
            int expected = (16 / scale) * (16 / scale);
            if (grid == null || grid.length != expected) {
                throw new IOException("Invalid scales length for scale " + scale);
            }
            for (int argb : grid) {
                out.writeInt(argb);
            }
        }
    }

    private static void writeHeights(Map<Integer, short[]> heights, DataOutputStream out) throws IOException {
        for (int scale : SCALES) {
            short[] grid = heights.get(scale);
            int expected = (16 / scale) * (16 / scale);
            if (grid == null || grid.length != expected) {
                throw new IOException("Invalid heights length for scale " + scale);
            }
            for (short y : grid) {
                out.writeShort(y);
            }
        }
    }

    public static ChunkTile readTile(InputStream is) throws IOException {
        PushbackInputStream in = new PushbackInputStream(is, MAGIC.length);
        byte[] magic = new byte[MAGIC.length];
        int got = 0;
        while (got < magic.length) {
            int read = in.read(magic, got, magic.length - got);
            if (read < 0)
                throw new EOFException("Cache file is too short");
            got += read;
        }
        if (!Arrays.equals(magic, MAGIC)) {
            in.unread(magic);
            return readLegacyTile(in);
        }
        DataInputStream data = new DataInputStream(in);
        int version = data.readUnsignedByte();
        if (version < 2 || version > CACHE_VERSION)
            throw new IOException("Unsupported cache version " + version + " (expected " + CACHE_VERSION + ")");
        return readCurrentTile(data, version);
    }

    /** A file without the {@code NMap} prefix is a master color grid. */
    private static ChunkTile readLegacyTile(InputStream is) throws IOException {
        var paletteScales = readMap(is);
        if (is.read() != -1)
            throw new IOException("Legacy cache has unexpected extra data");
        Map<Integer, int[]> rgbScales = new HashMap<>();
        for (int scale : SCALES) {
            byte[] src = paletteScales.get(scale);
            int[] dst = new int[src.length];
            for (int i = 0; i < src.length; i++) {
                int rgb = ColorUtil.paletteByteToRgb(src[i]);
                dst[i] = rgb != 0 ? (LayerData.ALPHA_PRESHADED | rgb) : 0;
            }
            rgbScales.put(scale, dst);
        }
        var empty = prepareEmptyHeights();
        return new ChunkTile(List.of(new LayerData(rgbScales, empty, empty, empty)));
    }

    private static ChunkTile readCurrentTile(DataInputStream in, int version) throws IOException {
        var bakeSettings = readBakeSettings(in, version);
        int layerCount = in.readUnsignedByte();
        if (layerCount < 1 || layerCount > 64) {
            throw new IOException("Invalid layer count " + layerCount);
        }
        List<LayerData> layers = new ArrayList<>(layerCount);
        for (int i = 0; i < layerCount; i++) {
            var scales = readScales(in);
            var draws = readHeights(in);
            var floors = readHeights(in);
            var tops = readHeights(in);
            layers.add(new LayerData(scales, draws, floors, tops));
        }
        return new ChunkTile(layers, bakeSettings);
    }

    public static void saveTile(ChunkTile tile, OutputStream os) throws IOException {
        DataOutputStream out = new DataOutputStream(os);
        out.write(MAGIC);
        out.writeByte(CACHE_VERSION);
        if (tile.bakeSettings() == null) {
            throw new IOException("Cannot save a tile with no bake settings");
        }
        writeBakeSettings(tile.bakeSettings(), out);
        List<LayerData> layers = tile.layers();
        if (layers.isEmpty()) {
            throw new IOException("Cannot save empty ChunkTile");
        }
        out.writeByte(layers.size());
        for (LayerData layer : layers) {
            writeScales(layer.scales(), out);
            writeHeights(layer.draws(), out);
            writeHeights(layer.floors(), out);
            writeHeights(layer.tops(), out);
        }
        out.flush();
    }

    private static TileBakeSettings readBakeSettings(DataInputStream in, int version) throws IOException {
        int maxLayers = in.readInt();
        int minAirGap = in.readInt();
        int minY = in.readInt();
        int maxY = in.readInt();
        int flags = in.readUnsignedByte();
        String colorProvider = in.readUTF();
        var skipBlocks = readNames(in);
        var ceilingBlocks = readNames(in);
        var waterRendering = version >= 3 ? readWaterRendering(in, version) : WaterRenderingSettings.DEFAULT_VANILLA;
        int biomeBlendRadius = version >= 5 ? in.readUnsignedByte() : 0;
        return new TileBakeSettings(maxLayers, minAirGap, minY, maxY,
                (flags & 1) != 0, (flags & 2) != 0, colorProvider, skipBlocks, ceilingBlocks,
                waterRendering, biomeBlendRadius);
    }

    private static void writeBakeSettings(TileBakeSettings settings, DataOutputStream out) throws IOException {
        out.writeInt(settings.maxLayers());
        out.writeInt(settings.minAirGap());
        out.writeInt(settings.minY());
        out.writeInt(settings.maxY());
        out.writeByte((settings.skipCeiling() ? 1 : 0) | (settings.hasCeiling() ? 2 : 0));
        out.writeUTF(settings.colorProvider());
        writeNames(settings.skipBlocks(), out);
        writeNames(settings.ceilingBlocks(), out);
        writeWaterRendering(settings.waterRendering(), out);
        out.writeByte(settings.biomeBlendRadius());
    }

    private static WaterRenderingSettings readWaterRendering(DataInputStream in, int version) throws IOException {
        int modeOrdinal = in.readUnsignedByte();
        var modes = WaterRenderingSettings.Mode.values();
        if (modeOrdinal >= modes.length)
            throw new IOException("Invalid water rendering mode ordinal " + modeOrdinal);
        float minOpacity = in.readFloat();
        float maxOpacity = in.readFloat();
        int depthForMaxOpacity = in.readInt();
        int maxSampledDepth = in.readInt();
        float underwaterDarken = in.readFloat();
        boolean checkerboard = version >= 4 ? in.readBoolean() : true;
        return new WaterRenderingSettings(modes[modeOrdinal], minOpacity, maxOpacity,
                depthForMaxOpacity, maxSampledDepth, underwaterDarken, checkerboard);
    }

    private static void writeWaterRendering(WaterRenderingSettings water, DataOutputStream out) throws IOException {
        out.writeByte(water.mode().ordinal());
        out.writeFloat(water.minOpacity());
        out.writeFloat(water.maxOpacity());
        out.writeInt(water.depthForMaxOpacity());
        out.writeInt(water.maxSampledDepth());
        out.writeFloat(water.underwaterDarken());
        out.writeBoolean(water.checkerboard());
    }

    private static List<String> readNames(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        if (count > 1024) {
            throw new IOException("Invalid material list length " + count);
        }
        List<String> names = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            names.add(in.readUTF());
        }
        return names;
    }

    private static void writeNames(List<String> names, DataOutputStream out) throws IOException {
        out.writeShort(names.size());
        for (var name : names) {
            out.writeUTF(name);
        }
    }
}
