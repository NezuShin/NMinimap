package su.nezushin.nminimap.chunks.colors;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;

/**
 * Configurable block color provider backed by {@code colors/blocks.yml}, {@code colors/biomes.yml},
 * and {@code colors/colormaps/*.png}.
 * <p>
 * Supports per-material and per-block-data rules ({@code "MATERIAL[k=v]"} keys),
 * optional biome tinting ({@link BiomeModifier}), and a SHA-256 content fingerprint in {@link #id()} so any
 * color or colormap edit automatically invalidates cached chunk tiles.
 */
public final class CustomBlockColorProvider implements BlockColorProvider {

    public record ColorRule(int baseRgb, BiomeModifier biome) {
    }

    public record PropertyMatch(String key, String value) {
    }

    public record StateColorRule(List<PropertyMatch> matches, ColorRule rule) {
    }

    public record MaterialRules(ColorRule defaultRule, List<StateColorRule> stateRules) {
    }

    private final String id;
    private final Map<Material, MaterialRules> rulesByMaterial;
    private final BiomeColorResolver biomeResolver;
    private final boolean usesBiomes;

    public CustomBlockColorProvider(String fingerprint,
                                    Map<Material, MaterialRules> rulesByMaterial,
                                    BiomeColorResolver biomeResolver,
                                    boolean usesBiomes) {
        this.id = "custom:" + fingerprint;
        this.rulesByMaterial = rulesByMaterial;
        this.biomeResolver = biomeResolver;
        this.usesBiomes = usesBiomes;
    }

    /** Loads the provider from {@code plugins/NMinimap/colors/}. */
    public static CustomBlockColorProvider load(File colorsDir, Logger logger) throws IOException {
        File blocksFile = new File(colorsDir, "blocks.yml");
        File biomesFile = new File(colorsDir, "biomes.yml");
        File colormapsDir = new File(colorsDir, "colormaps");

        byte[] blocksBytes = readOptionalBytes(blocksFile);
        byte[] biomesBytes = readOptionalBytes(biomesFile);
        Map<String, byte[]> colormapBytes = loadColormapFiles(colormapsDir);

        return fromRawBytes(blocksBytes, biomesBytes, colormapBytes,
                BiomeColorResolver.defaultServerAnchor(), logger);
    }

    /** Builds a provider directly from raw file bytes (also used by tests). */
    public static CustomBlockColorProvider fromRawBytes(byte[] blocksBytes, byte[] biomesBytes,
                                                        Map<String, byte[]> colormapBytes,
                                                        Class<?> serverResourceAnchor, Logger logger) throws IOException {
        TreeMap<String, byte[]> sortedColormaps = new TreeMap<>();
        if (colormapBytes != null) {
            for (var entry : colormapBytes.entrySet()) {
                sortedColormaps.put(BiomeColorResolver.normalizeColormapName(entry.getKey()), entry.getValue());
            }
        }
        String fingerprint = computeFingerprint(blocksBytes, biomesBytes, sortedColormaps);

        YamlConfiguration blocksYaml = parseYaml(blocksBytes, "colors/blocks.yml", logger);
        YamlConfiguration biomesYaml = parseYaml(biomesBytes, "colors/biomes.yml", logger);

        Map<String, ColorMap> colormaps = new HashMap<>();
        for (var entry : sortedColormaps.entrySet()) {
            try {
                colormaps.put(entry.getKey(), ColorMap.fromBytes(entry.getValue(), 0xFFFFFF));
            } catch (IOException ex) {
                warn(logger, "Failed to read colormap '" + entry.getKey() + "': " + ex.getMessage());
            }
        }

        BiomeColorResolver resolver = new BiomeColorResolver(colormaps, biomesYaml, serverResourceAnchor, logger);

        Map<Material, ColorRule> defaults = new EnumMap<>(Material.class);
        Map<Material, List<StateColorRule>> states = new EnumMap<>(Material.class);
        boolean[] anyBiome = {false};

        if (blocksYaml.isConfigurationSection("blocks")) {
            ConfigurationSection sec = blocksYaml.getConfigurationSection("blocks");
            for (String rawKey : sec.getKeys(false)) {
                Object val = sec.get(rawKey);
                parseBlockEntry(rawKey, val, defaults, states, anyBiome, logger);
            }
        }

        Map<Material, MaterialRules> compiled = new EnumMap<>(Material.class);
        for (Material mat : Material.values()) {
            ColorRule def = defaults.get(mat);
            List<StateColorRule> st = states.get(mat);
            if (def == null && (st == null || st.isEmpty()))
                continue;
            List<StateColorRule> sortedStates;
            if (st != null && !st.isEmpty()) {
                sortedStates = new ArrayList<>(st);
                sortedStates.sort(Comparator.comparingInt((StateColorRule r) -> r.matches().size()).reversed());
                sortedStates = List.copyOf(sortedStates);
            } else {
                sortedStates = List.of();
            }
            compiled.put(mat, new MaterialRules(def, sortedStates));
        }

        return new CustomBlockColorProvider(fingerprint, compiled, resolver, anyBiome[0]);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public boolean usesBiomes() {
        return usesBiomes;
    }

    public int getRuleCount() {
        return rulesByMaterial.size();
    }

    public BiomeColorResolver getBiomeResolver() {
        return biomeResolver;
    }

    @Override
    public int getBlockRgb(ChunkSnapshot chunk, int x, int y, int z) {
        return getBlockRgb(chunk, null, x, y, z, 0);
    }

    @Override
    public int getBlockRgb(ChunkSnapshot chunk, ChunkSnapshot[] neighbors, int x, int y, int z, int biomeBlendRadius) {
        Material material = chunk.getBlockType(x, y, z);
        MaterialRules rules = rulesByMaterial.get(material);
        if (rules == null)
            return chunk.getBlockData(x, y, z).getMapColor().asRGB() & 0xFFFFFF;

        ColorRule matched = null;
        if (!rules.stateRules().isEmpty()) {
            String blockDataStr = chunk.getBlockData(x, y, z).getAsString();
            matched = matchStateRule(rules.stateRules(), blockDataStr);
        }
        if (matched == null)
            matched = rules.defaultRule();
        if (matched == null)
            return chunk.getBlockData(x, y, z).getMapColor().asRGB() & 0xFFFFFF;

        if (matched.biome() == BiomeModifier.NONE)
            return matched.baseRgb();

        int tint = biomeBlendRadius > 0
                ? blendBiomeTint(chunk, neighbors, x, y, z, matched.biome(), biomeBlendRadius)
                : biomeResolver.resolve(chunk.getBiome(x, y, z)).forModifier(matched.biome());
        return multiplyRgb(matched.baseRgb(), tint);
    }

    private int blendBiomeTint(ChunkSnapshot center, ChunkSnapshot[] neighbors, int x, int y, int z,
                               BiomeModifier modifier, int radius) {
        int r = Math.min(7, radius);
        int rSum = 0, gSum = 0, bSum = 0, count = 0;
        Biome lastBiome = null;
        int lastTint = 0;

        for (int dz = -r; dz <= r; dz++) {
            int wz = z + dz;
            int czOff;
            int lz;
            if (wz < 0) {
                czOff = 0;
                lz = wz + 16;
            } else if (wz >= 16) {
                czOff = 2;
                lz = wz - 16;
            } else {
                czOff = 1;
                lz = wz;
            }
            int rowBase = czOff * 3;
            for (int dx = -r; dx <= r; dx++) {
                int wx = x + dx;
                int cxOff;
                int lx;
                if (wx < 0) {
                    cxOff = 0;
                    lx = wx + 16;
                } else if (wx >= 16) {
                    cxOff = 2;
                    lx = wx - 16;
                } else {
                    cxOff = 1;
                    lx = wx;
                }
                ChunkSnapshot snap = (cxOff == 1 && czOff == 1)
                        ? center
                        : (neighbors != null ? neighbors[cxOff + rowBase] : null);
                if (snap == null)
                    continue;
                Biome biome = snap.getBiome(lx, y, lz);
                int tint;
                if (biome == lastBiome) {
                    tint = lastTint;
                } else {
                    lastBiome = biome;
                    lastTint = tint = biomeResolver.resolve(biome).forModifier(modifier);
                }
                rSum += (tint >> 16) & 0xFF;
                gSum += (tint >> 8) & 0xFF;
                bSum += tint & 0xFF;
                count++;
            }
        }
        if (count == 0)
            return biomeResolver.resolve(center.getBiome(x, y, z)).forModifier(modifier);
        int avgR = (rSum + count / 2) / count;
        int avgG = (gSum + count / 2) / count;
        int avgB = (bSum + count / 2) / count;
        return (avgR << 16) | (avgG << 8) | avgB;
    }

    /** Evaluates a rule for a given material, block-data string, and biome key (useful for direct lookups & tests). */
    public Integer resolveRgb(Material material, String blockDataAsString, String biomeKey) {
        MaterialRules rules = rulesByMaterial.get(material);
        if (rules == null)
            return null;
        ColorRule matched = null;
        if (!rules.stateRules().isEmpty() && blockDataAsString != null) {
            matched = matchStateRule(rules.stateRules(), blockDataAsString);
        }
        if (matched == null)
            matched = rules.defaultRule();
        if (matched == null)
            return null;
        if (matched.biome() == BiomeModifier.NONE)
            return matched.baseRgb();
        int tint = biomeResolver.resolveByKey(biomeKey).forModifier(matched.biome());
        return multiplyRgb(matched.baseRgb(), tint);
    }

    public static int multiplyRgb(int baseRgb, int tintRgb) {
        if ((baseRgb & 0xFFFFFF) == 0xFFFFFF)
            return tintRgb & 0xFFFFFF;
        int r = (((baseRgb >> 16) & 0xFF) * ((tintRgb >> 16) & 0xFF)) / 255;
        int g = (((baseRgb >> 8) & 0xFF) * ((tintRgb >> 8) & 0xFF)) / 255;
        int b = ((baseRgb & 0xFF) * (tintRgb & 0xFF)) / 255;
        return (r << 16) | (g << 8) | b;
    }

    private static ColorRule matchStateRule(List<StateColorRule> stateRules, String blockDataStr) {
        int open = blockDataStr.indexOf('[');
        if (open < 0)
            return null;
        int close = blockDataStr.indexOf(']', open + 1);
        if (close < 0)
            return null;

        for (StateColorRule candidate : stateRules) {
            boolean allMatch = true;
            for (PropertyMatch pm : candidate.matches()) {
                if (!hasProperty(blockDataStr, open, close, pm.key(), pm.value())) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch)
                return candidate.rule();
        }
        return null;
    }

    /** Zero-allocation check for {@code key=value} as a complete comma-delimited token inside {@code [...]}. */
    static boolean hasProperty(String str, int open, int close, String key, String value) {
        int keyLen = key.length();
        int valLen = value.length();
        int pos = open + 1;
        while (pos < close) {
            int comma = str.indexOf(',', pos);
            int end = (comma < 0 || comma > close) ? close : comma;
            if (end - pos == keyLen + 1 + valLen
                    && str.charAt(pos + keyLen) == '='
                    && str.regionMatches(pos, key, 0, keyLen)
                    && str.regionMatches(pos + keyLen + 1, value, 0, valLen)) {
                return true;
            }
            pos = end + 1;
        }
        return false;
    }

    private static void parseBlockEntry(String rawKey, Object val,
                                        Map<Material, ColorRule> defaults,
                                        Map<Material, List<StateColorRule>> states,
                                        boolean[] anyBiome, Logger logger) {
        String key = rawKey.trim();
        int bracket = key.indexOf('[');
        String matPart = bracket >= 0 ? key.substring(0, bracket).trim() : key;
        String propsPart = null;
        if (bracket >= 0) {
            int endBracket = key.lastIndexOf(']');
            if (endBracket <= bracket) {
                warn(logger, "Malformed block selector in blocks.yml: " + rawKey);
                return;
            }
            propsPart = key.substring(bracket + 1, endBracket).trim();
        }

        Material material = resolveMaterial(matPart);
        if (material == null)
            return; // Silently ignore materials from newer/older MC versions

        if (propsPart != null) {
            List<PropertyMatch> matches = parseProperties(propsPart, logger, rawKey);
            if (matches.isEmpty())
                return;
            ColorRule rule = parseRuleValue(val, logger, rawKey);
            if (rule != null) {
                if (rule.biome() != BiomeModifier.NONE)
                    anyBiome[0] = true;
                states.computeIfAbsent(material, k -> new ArrayList<>()).add(new StateColorRule(matches, rule));
            }
            return;
        }

        ColorRule rule = parseRuleValue(val, logger, rawKey);
        if (rule != null) {
            if (rule.biome() != BiomeModifier.NONE)
                anyBiome[0] = true;
            defaults.put(material, rule);
        }
    }

    private static ColorRule parseRuleValue(Object val, Logger logger, String path) {
        if (val instanceof String s) {
            Integer rgb = BiomeColorResolver.parseHexColor(s);
            if (rgb == null) {
                warn(logger, "Invalid hex color '" + s + "' in blocks.yml for " + path);
                return null;
            }
            return new ColorRule(rgb, BiomeModifier.NONE);
        }
        if (val instanceof ConfigurationSection sec) {
            return parseRuleSection(sec, logger, path);
        }
        if (val instanceof Map<?, ?> map) {
            String colorStr = map.get("color") != null ? String.valueOf(map.get("color")) : null;
            String biomeStr = map.get("biome") != null ? String.valueOf(map.get("biome")) : null;
            return buildColorRule(colorStr, biomeStr, logger, path);
        }
        warn(logger, "Unsupported rule value in blocks.yml for " + path);
        return null;
    }

    private static ColorRule parseRuleSection(ConfigurationSection sec, Logger logger, String path) {
        String colorStr = sec.contains("color") ? sec.getString("color") : null;
        String biomeStr = sec.contains("biome") ? sec.getString("biome") : null;
        return buildColorRule(colorStr, biomeStr, logger, path);
    }

    private static ColorRule buildColorRule(String colorStr, String biomeStr, Logger logger, String path) {
        BiomeModifier biome;
        try {
            biome = BiomeModifier.parse(biomeStr);
        } catch (IllegalArgumentException ex) {
            warn(logger, ex.getMessage() + " in blocks.yml for " + path);
            return null;
        }

        int rgb;
        if (colorStr != null) {
            Integer parsed = BiomeColorResolver.parseHexColor(colorStr);
            if (parsed == null) {
                warn(logger, "Invalid hex color '" + colorStr + "' in blocks.yml for " + path);
                return null;
            }
            rgb = parsed;
        } else if (biome != BiomeModifier.NONE) {
            rgb = 0xFFFFFF;
        } else {
            warn(logger, "Missing color in blocks.yml for " + path);
            return null;
        }
        return new ColorRule(rgb, biome);
    }

    private static List<PropertyMatch> parseProperties(String raw, Logger logger, String path) {
        List<PropertyMatch> list = new ArrayList<>();
        if (raw == null || raw.isBlank())
            return list;
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty())
                continue;
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq >= trimmed.length() - 1) {
                warn(logger, "Invalid block-data property '" + trimmed + "' in blocks.yml for " + path);
                return List.of();
            }
            String k = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String v = trimmed.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
            list.add(new PropertyMatch(k, v));
        }
        return list;
    }

    private static Material resolveMaterial(String raw) {
        String name = raw.trim();
        if (name.toLowerCase(Locale.ROOT).startsWith("minecraft:"))
            name = name.substring("minecraft:".length());
        try {
            return Material.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Map<String, byte[]> loadColormapFiles(File colormapsDir) throws IOException {
        Map<String, byte[]> result = new TreeMap<>();
        if (colormapsDir == null || !colormapsDir.isDirectory())
            return result;
        var root = colormapsDir.toPath();
        try (var walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                    .sorted()
                    .forEach(p -> {
                        String rel = root.relativize(p).toString().replace('\\', '/').toLowerCase(Locale.ROOT);
                        try {
                            result.put(rel, Files.readAllBytes(p));
                        } catch (IOException ignored) {
                        }
                    });
        }
        return result;
    }

    private static byte[] readOptionalBytes(File file) throws IOException {
        if (file == null || !file.isFile())
            return new byte[0];
        return Files.readAllBytes(file.toPath());
    }

    private static YamlConfiguration parseYaml(byte[] bytes, String label, Logger logger) {
        YamlConfiguration yaml = new YamlConfiguration();
        if (bytes == null || bytes.length == 0)
            return yaml;
        try {
            yaml.load(new StringReader(new String(bytes, StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            warn(logger, "Failed to parse " + label + ": " + ex.getMessage());
        }
        return yaml;
    }

    private static String computeFingerprint(byte[] blocksBytes, byte[] biomesBytes, TreeMap<String, byte[]> colormaps) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            updateDigest(md, blocksBytes);
            updateDigest(md, biomesBytes);
            for (var entry : colormaps.entrySet()) {
                updateDigest(md, entry.getKey().getBytes(StandardCharsets.UTF_8));
                updateDigest(md, entry.getValue());
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(Character.forDigit((digest[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(digest[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (Exception ex) {
            return "0";
        }
    }

    private static void updateDigest(MessageDigest md, byte[] part) {
        int len = part != null ? part.length : 0;
        md.update((byte) (len >> 24));
        md.update((byte) (len >> 16));
        md.update((byte) (len >> 8));
        md.update((byte) len);
        if (len > 0)
            md.update(part);
    }

    private static void warn(Logger logger, String msg) {
        if (logger != null)
            logger.warning(msg);
    }
}
