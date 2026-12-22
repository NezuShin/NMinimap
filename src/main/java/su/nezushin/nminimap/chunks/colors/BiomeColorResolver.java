package su.nezushin.nminimap.chunks.colors;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.block.Biome;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Resolves biome tint colors (grass, foliage, dry_foliage, water) for any {@link Biome}.
 * <p>
 * Resolution order per biome key:
 * <ol>
 *     <li>Admin overrides / custom datapack entries from {@code colors/biomes.yml}</li>
 *     <li>Vanilla server JAR resource {@code /data/minecraft/worldgen/biome/<name>.json}</li>
 *     <li>{@code default:} section in {@code colors/biomes.yml}</li>
 * </ol>
 * Results are cached per {@link Biome} for zero-allocation hot-path lookups during chunk rendering.
 */
public final class BiomeColorResolver {

    public static final int DEFAULT_WATER = 0x3F76E4;
    private static final int SWAMP_GRASS = 0x6A7039;

    public record BiomeParams(double temperature, double downfall,
                              Integer water, Integer grass, Integer foliage, Integer dryFoliage,
                              String grassModifier,
                              String grassColormap, String foliageColormap,
                              String dryFoliageColormap, String waterColormap) {
    }

    public record ResolvedColors(int grass, int foliage, int dryFoliage, int water) {
        public int forModifier(BiomeModifier modifier) {
            return switch (modifier) {
                case GRASS -> grass;
                case FOLIAGE -> foliage;
                case DRY_FOLIAGE -> dryFoliage;
                case WATER -> water;
                case NONE -> 0xFFFFFF;
            };
        }
    }

    private final Map<String, ColorMap> colormaps;
    private final ColorMap fallbackGrassMap;
    private final ColorMap fallbackFoliageMap;
    private final ColorMap fallbackDryFoliageMap;
    private final BiomeParams defaultParams;
    private final Map<String, BiomeParams> yamlOverrides;
    private final Class<?> serverResourceAnchor;
    private final Logger logger;

    private final Map<Biome, ResolvedColors> biomeCache = new ConcurrentHashMap<>();
    private final Map<String, ResolvedColors> keyCache = new ConcurrentHashMap<>();
    private final java.util.Set<String> warnedMissingBiomes = ConcurrentHashMap.newKeySet();

    public BiomeColorResolver(Map<String, ColorMap> colormaps,
                              YamlConfiguration biomesYaml,
                              Class<?> serverResourceAnchor, Logger logger) {
        this.colormaps = new HashMap<>();
        if (colormaps != null) {
            for (var entry : colormaps.entrySet()) {
                this.colormaps.put(normalizeColormapName(entry.getKey()), entry.getValue());
            }
        }
        this.fallbackGrassMap = this.colormaps.getOrDefault("grass.png", ColorMap.solid(0x79C05A));
        this.fallbackFoliageMap = this.colormaps.getOrDefault("foliage.png", ColorMap.solid(0x59AE30));
        this.fallbackDryFoliageMap = this.colormaps.getOrDefault("dry_foliage.png", ColorMap.solid(0xA37B4E));
        this.serverResourceAnchor = serverResourceAnchor;
        this.logger = logger;

        BiomeParams fallbackDefault = new BiomeParams(0.5, 0.5, DEFAULT_WATER, null, null, null, null,
                "grass.png", "foliage.png", "dry_foliage.png", null);
        if (biomesYaml != null && biomesYaml.isConfigurationSection("default")) {
            fallbackDefault = parseYamlParams(biomesYaml.getConfigurationSection("default"), fallbackDefault);
        }
        this.defaultParams = fallbackDefault;

        this.yamlOverrides = new HashMap<>();
        if (biomesYaml != null && biomesYaml.isConfigurationSection("biomes")) {
            var sec = biomesYaml.getConfigurationSection("biomes");
            for (String key : sec.getKeys(false)) {
                var sub = sec.getConfigurationSection(key);
                if (sub != null) {
                    String normalized = normalizeBiomeKey(key);
                    yamlOverrides.put(normalized, parseYamlParams(sub, null));
                }
            }
        }
    }

    /** Fast hot-path lookup by Bukkit {@link Biome}. */
    public ResolvedColors resolve(Biome biome) {
        if (biome == null)
            return compute(defaultParams);
        return biomeCache.computeIfAbsent(biome, b -> resolveByKey(b.getKey().toString()));
    }

    /** Lookup by namespaced biome key (e.g. {@code "minecraft:plains"} or {@code "terralith:sakura_grove"}). */
    public ResolvedColors resolveByKey(String biomeKey) {
        String key = normalizeBiomeKey(biomeKey);
        return keyCache.computeIfAbsent(key, this::loadAndCompute);
    }

    private ResolvedColors loadAndCompute(String key) {
        BiomeParams base = loadServerBiomeJson(key);
        if (base == null)
            base = defaultParams;

        BiomeParams override = yamlOverrides.get(key);
        return compute(base, override);
    }

    private ResolvedColors compute(BiomeParams base) {
        return compute(base, null);
    }

    private ResolvedColors compute(BiomeParams base, BiomeParams override) {
        double temp = (override != null && !Double.isNaN(override.temperature())) ? override.temperature()
                : (!Double.isNaN(base.temperature()) ? base.temperature() : defaultParams.temperature());
        double down = (override != null && !Double.isNaN(override.downfall())) ? override.downfall()
                : (!Double.isNaN(base.downfall()) ? base.downfall() : defaultParams.downfall());

        String grassMod = (override != null && override.grassModifier() != null) ? override.grassModifier()
                : base.grassModifier();

        int grass;
        if (override != null && override.grassColormap() != null) {
            grass = resolveColormap(override.grassColormap(), fallbackGrassMap).sample(temp, down);
            grass = applyGrassModifier(grass, grassMod);
        } else if (base.grass() != null) {
            grass = base.grass();
        } else {
            grass = resolveColormap(defaultParams.grassColormap(), fallbackGrassMap).sample(temp, down);
            grass = applyGrassModifier(grass, grassMod);
        }

        int foliage;
        if (override != null && override.foliageColormap() != null) {
            foliage = resolveColormap(override.foliageColormap(), fallbackFoliageMap).sample(temp, down);
        } else if (base.foliage() != null) {
            foliage = base.foliage();
        } else {
            foliage = resolveColormap(defaultParams.foliageColormap(), fallbackFoliageMap).sample(temp, down);
        }

        int dryFoliage;
        if (override != null && override.dryFoliageColormap() != null) {
            dryFoliage = resolveColormap(override.dryFoliageColormap(), fallbackDryFoliageMap).sample(temp, down);
        } else if (base.dryFoliage() != null) {
            dryFoliage = base.dryFoliage();
        } else {
            dryFoliage = resolveColormap(defaultParams.dryFoliageColormap(), fallbackDryFoliageMap).sample(temp, down);
        }

        int water;
        if (override != null && override.waterColormap() != null) {
            water = resolveColormap(override.waterColormap(), ColorMap.solid(DEFAULT_WATER)).sample(temp, down);
        } else if (base.water() != null) {
            water = base.water();
        } else if (defaultParams.waterColormap() != null) {
            water = resolveColormap(defaultParams.waterColormap(), ColorMap.solid(DEFAULT_WATER)).sample(temp, down);
        } else {
            water = DEFAULT_WATER;
        }

        return new ResolvedColors(grass & 0xFFFFFF, foliage & 0xFFFFFF, dryFoliage & 0xFFFFFF, water & 0xFFFFFF);
    }

    private static int applyGrassModifier(int grass, String grassModifier) {
        if (grassModifier == null)
            return grass;
        String mod = grassModifier.toLowerCase(Locale.ROOT);
        if (mod.equals("dark_forest"))
            return ((grass & 0xFEFEFE) + 0x28340A) >> 1;
        if (mod.equals("swamp"))
            return SWAMP_GRASS;
        return grass;
    }

    private ColorMap resolveColormap(String name, ColorMap fallback) {
        if (name == null || name.isBlank())
            return fallback;
        String key = normalizeColormapName(name);
        ColorMap cm = colormaps.get(key);
        if (cm == null && !key.endsWith(".png"))
            cm = colormaps.get(key + ".png");
        if (cm == null) {
            if (logger != null)
                logger.warning("Colormap '" + name + "' not found in colors/colormaps/, using fallback");
            return fallback;
        }
        return cm;
    }

    public static String normalizeColormapName(String name) {
        return name.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private BiomeParams loadServerBiomeJson(String namespacedKey) {
        if (!namespacedKey.startsWith("minecraft:"))
            return null;
        String name = namespacedKey.substring("minecraft:".length());
        String resourcePath = "/data/minecraft/worldgen/biome/" + name + ".json";
        try (InputStream is = openServerResource(resourcePath)) {
            if (is == null) {
                if (logger != null && warnedMissingBiomes.add(namespacedKey)) {
                    logger.warning("Biome JSON not found in server JAR: " + resourcePath + " (using default biome colors)");
                }
                return null;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
            double temp = root.has("temperature") ? root.get("temperature").getAsDouble() : Double.NaN;
            double down = root.has("downfall") ? root.get("downfall").getAsDouble() : Double.NaN;
            JsonObject effects = root.has("effects") && root.get("effects").isJsonObject()
                    ? root.getAsJsonObject("effects") : null;
            Integer water = readJsonColor(effects, "water_color");
            Integer grass = readJsonColor(effects, "grass_color");
            Integer foliage = readJsonColor(effects, "foliage_color");
            Integer dryFoliage = readJsonColor(effects, "dry_foliage_color");
            String modifier = (effects != null && effects.has("grass_color_modifier"))
                    ? effects.get("grass_color_modifier").getAsString() : null;
            return new BiomeParams(temp, down, water, grass, foliage, dryFoliage, modifier,
                    null, null, null, null);
        } catch (Exception ex) {
            if (logger != null && warnedMissingBiomes.add(namespacedKey)) {
                logger.warning("Failed to parse biome JSON " + resourcePath + ": " + ex.getMessage());
            }
            return null;
        }
    }

    private InputStream openServerResource(String resourcePath) {
        if (serverResourceAnchor != null) {
            InputStream is = serverResourceAnchor.getResourceAsStream(resourcePath);
            if (is != null)
                return is;
        }
        String relPath = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        try {
            Class<?> mcServer = Class.forName("net.minecraft.server.MinecraftServer");
            InputStream is = mcServer.getResourceAsStream(resourcePath);
            if (is != null)
                return is;
        } catch (Throwable ignored) {
        }
        ClassLoader ctx = Thread.currentThread().getContextClassLoader();
        if (ctx != null) {
            InputStream is = ctx.getResourceAsStream(relPath);
            if (is != null)
                return is;
        }
        return BiomeColorResolver.class.getResourceAsStream(resourcePath);
    }

    private static BiomeParams parseYamlParams(ConfigurationSection sec, BiomeParams defaults) {
        double temp = sec.contains("temperature") ? sec.getDouble("temperature")
                : (defaults != null ? defaults.temperature() : Double.NaN);
        double down = sec.contains("downfall") ? sec.getDouble("downfall")
                : (defaults != null ? defaults.downfall() : Double.NaN);
        String modifier = sec.contains("grass-modifier") ? sec.getString("grass-modifier")
                : (defaults != null ? defaults.grassModifier() : null);

        String grassCm = defaults != null ? defaults.grassColormap() : null;
        String foliageCm = defaults != null ? defaults.foliageColormap() : null;
        String dryFoliageCm = defaults != null ? defaults.dryFoliageColormap() : null;
        String waterCm = defaults != null ? defaults.waterColormap() : null;
        if (sec.isConfigurationSection("colormaps")) {
            var cm = sec.getConfigurationSection("colormaps");
            if (cm.contains("grass")) grassCm = cm.getString("grass");
            if (cm.contains("foliage")) foliageCm = cm.getString("foliage");
            if (cm.contains("dry-foliage")) dryFoliageCm = cm.getString("dry-foliage");
            else if (cm.contains("dry_foliage")) dryFoliageCm = cm.getString("dry_foliage");
            if (cm.contains("water")) waterCm = cm.getString("water");
        }

        return new BiomeParams(temp, down, null, null, null, null, modifier,
                grassCm, foliageCm, dryFoliageCm, waterCm);
    }

    private static Integer readJsonColor(JsonObject obj, String field) {
        if (obj == null || !obj.has(field))
            return null;
        JsonElement el = obj.get(field);
        if (el.isJsonPrimitive()) {
            var prim = el.getAsJsonPrimitive();
            if (prim.isNumber())
                return prim.getAsInt() & 0xFFFFFF;
            if (prim.isString())
                return parseHexColor(prim.getAsString());
        }
        return null;
    }

    public static Integer parseHexColor(String raw) {
        if (raw == null)
            return null;
        String s = raw.trim();
        if (s.startsWith("#"))
            s = s.substring(1);
        else if (s.startsWith("0x") || s.startsWith("0X"))
            s = s.substring(2);
        if (s.length() != 6)
            return null;
        try {
            return Integer.parseInt(s, 16) & 0xFFFFFF;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static String normalizeBiomeKey(String key) {
        if (key == null || key.isBlank())
            return "minecraft:plains";
        String lower = key.trim().toLowerCase(Locale.ROOT);
        return lower.contains(":") ? lower : "minecraft:" + lower;
    }

    /** Returns the server implementation class used as the resource anchor, or {@code null} in unit tests. */
    public static Class<?> defaultServerAnchor() {
        try {
            var server = Bukkit.getServer();
            return server != null ? server.getClass() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
