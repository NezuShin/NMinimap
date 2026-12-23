package su.nezushin.nminimap.util.config;

import com.google.common.collect.Lists;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.util.NumberConversions;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.api.MapScale;
import su.nezushin.nminimap.chunks.colors.BlockColorProvider;
import su.nezushin.nminimap.chunks.colors.CustomBlockColorProvider;
import su.nezushin.nminimap.chunks.colors.VanillaBlockColorProvider;
import su.nezushin.nminimap.markers.impl.LocationMarker;
import su.nezushin.nminimap.util.ChunkLoadingUtil;
import su.nezushin.nminimap.util.PerWorldSettingsUtil;
import su.nezushin.nminimap.util.RenderUtil;
import su.nezushin.nminimap.util.config.updater.ConfigUpdater;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

public class Config {

    public static FileConfiguration config;

    public static int mapId, maxRenderThreads = 30, mysqlPort, mapRenderInterval, mapPixelSize = 40, wgRegionUpdateInterval, mobRadarUpdateInterval,
            mapDisplayOffsetX = 60, mapDisplayOffsetY = 60, mapDisplayScaleDefault = 0,
            multiLayerMaxLayers = 4, multiLayerMinAirGap = 1, multiLayerDarkenDistance = 32,
            multiLayerConnectedMinOverlap = 1, multiLayerConnectedMaxYDiff = 8, multiLayerConnectedMaxDistance = 0,
            biomeBlendRadius = 2;

    public static List<Integer> mapDisplayScaleAllowed = List.of(1, 2, 4, 6, 8);

    public static double maxScale = 8.0;

    public static MapScale defaultScale = MapScale.CLOSE;

    public static float multiLayerDarkenMin = 0.5f, multiLayerDarkenMax = 1.0f;

    public static boolean allowFileCache = true, useMysql = false, mysqlUseSSL = false,
            resourcepackCopyMarkers = true, resourcepackCopyFrames = true, resourcepackCopyShaders = true,
            scaleUsePermission, scaleTabCompleteHalf = true, defaultEnableAnyway, defaultRightSide, defaultRound, defaultEnableMobRadar, renderNewChunks, disableModMapActivated,
            disableModMapAlways, enableModVoxelMap, enableModXaerosMap, enableModJourneyMap, skipCeiling, allowModRadar,
            packEnable1_21_11, packEnable26_1, packEnable26_2, packEnable26_3, packEnable26_4, packEnableStitch, packMcMetaChangeEnabled, checkForUpdates, cacheValidateWorlds, packUseFormats, cacheDeleteIfReadFailed, cacheReRenderWhenConfigChanged = true,
            useDisallowedWorldsRegex, anotherPlayerMarkerHideInvisibilityPotionEffect, anotherPlayerMarkerHidePermission, allowMobRadar, mobRadarUsePermission,
            commandPermissionUse, commandPermissionApplyToMinimap, keepUprightForPlayerMarker, rgbMode = true,
            multiLayerConnectedCaves = false;

    public static volatile BlockColorProvider blockColorProvider = VanillaBlockColorProvider.INSTANCE;

    public static WaterRenderingSettings waterRendering = WaterRenderingSettings.DEFAULT_VANILLA;

    public static long availableDiskSpaceThreshold = 14L * 1024L * 1024L * 1024L,
            availableRamThreshold = 10L * 1024L * 1024L * 1024L,
            cacheLoadDelay = 20;

    public static List<String> resourcepackCopyDestinations = new ArrayList<>(), resourcepackZipDestinations = new ArrayList<>(), defaultEnableBrands = new ArrayList<>();

    public static List<UndergroundLayer> undergroundLayers = new ArrayList<>();

    public static List<StaticMarker> staticMarkers = new ArrayList<>();

    public static List<PerWorldSettings> perWorldSettings = new ArrayList<>();

    public static Set<String> disallowedWorlds;

    public static Map<String, FrameDefinition> frames = new LinkedHashMap<>();

    public static Set<GameMode> anotherPlayerMarkerHideGameModes = EnumSet.noneOf(GameMode.class);

    public static Set<EntityType> mobRadarAllowedEntities = EnumSet.noneOf(EntityType.class),
            mobRadarDisallowedEntities = EnumSet.noneOf(EntityType.class);

    public static Set<Material> multiLayerSkipBlocks = EnumSet.noneOf(Material.class);

    public static String playerMarker, anotherPlayerMarker, mysqlHost, mysqlUser, mysqlPassword, mysqlDatabase, mysqlPlayersTableName, langName,
            packDescription, defaultFrame;

    public static Pattern disallowedWorldsRegex;

    public static File cacheFolder;

    public static double anotherPlayerMarkerHideRadiusXZ, anotherPlayerMarkerHideRadiusY, mobRadarHideRadiusXZ, mobRadarHideRadiusY;

    public static MobRadarMarkerSettings mobRadarDefaultMarker = new MobRadarMarkerSettings("red_marker", true);

    public static Map<EntityType, MobRadarMarkerSettings> mobRadarEntityIcons = new HashMap<>();

    public static void init() {
        var plugin = NMinimap.getInstance();
        var configFile = new File(plugin.getDataFolder() + File.separator + "config.yml");
        if (!configFile.exists()) {
            plugin.getConfig().options().copyDefaults(true);
            plugin.saveDefaultConfig();


            config = YamlConfiguration.loadConfiguration(configFile);

            if (!ChunkLoadingUtil.isPaper()) {
                config.set("max-render-threads", 1);
                config.set("scale.max-scale", 2);
                try {
                    config.save(configFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
        } else {
            config = YamlConfiguration.loadConfiguration(configFile);
            migrateLegacyCopyDefaults();
            migrateLegacyMapDisplayScale();

            if (config.getBoolean("config.allow-config-updates", true))
                try {
                    ConfigUpdater.update(NMinimap.getInstance(), "config.yml", configFile, config,
                            "static-markers",
                            "underground-layers",
                            "per-world-settings",
                            "markers.sizes",
                            "markers.mob-radar.mob-markers",
                            "frames"
                    );

                    config = YamlConfiguration.loadConfiguration(configFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
        }

        maxRenderThreads = config.getInt("max-render-threads", 30);

        commandPermissionUse = config.getBoolean("command-permission.use", false);
        commandPermissionApplyToMinimap = config.getBoolean("command-permission.apply-to-minimap", false);

        allowFileCache = config.getBoolean("cache.allow-file-cache", true);
        renderNewChunks = config.getBoolean("cache.render-new-chunks", false);

        cacheValidateWorlds = config.getBoolean("cache.validate-worlds", false);
        cacheDeleteIfReadFailed = config.getBoolean("cache.delete-if-read-failed", true);
        cacheReRenderWhenConfigChanged = config.getBoolean("cache.re-render-when-config-changed", true);

        cacheLoadDelay = config.getInt("cache.load-delay", 0);

        availableDiskSpaceThreshold = parseSize(config.getString("cache.available-disk-space-threshold", "1G"));
        availableRamThreshold = parseSize(config.getString("cache.available-ram-threshold", "10G"));

        mapId = config.getInt("map-id", 0);
        rgbMode = config.getBoolean("rgb-mode", true);
        blockColorProvider = loadCustomColorProvider();

        mapRenderInterval = config.getInt("player-render-interval", 1);

        wgRegionUpdateInterval = config.getInt("worldguard-region-update-interval", 10);

        skipCeiling = config.getBoolean("skip-ceiling", true);

        biomeBlendRadius = Math.max(0, Math.min(7, config.getInt("biome-blend-radius", 2)));

        waterRendering = loadWaterRendering(config, "water-rendering", WaterRenderingSettings.DEFAULT_VANILLA);

        multiLayerMaxLayers = Math.max(1, config.getInt("multi-layer-render.max-layers", 4));
        multiLayerMinAirGap = Math.max(1, config.getInt("multi-layer-render.min-air-gap", 1));
        double legacyDarken = config.getDouble("multi-layer-render.darken", -1);
        double defaultDarkenMin = legacyDarken >= 0 ? legacyDarken : 0.5;
        double defaultDarkenMax = legacyDarken >= 0 ? legacyDarken : 1.0;
        multiLayerDarkenMin = (float) Math.min(1.0, Math.max(0.0, config.getDouble("multi-layer-render.darken-min", defaultDarkenMin)));
        multiLayerDarkenMax = (float) Math.min(1.0, Math.max(0.0, config.getDouble("multi-layer-render.darken-max", defaultDarkenMax)));
        multiLayerDarkenDistance = Math.max(0, config.getInt("multi-layer-render.darken-distance", 32));
        multiLayerConnectedCaves = config.getBoolean("multi-layer-render.connected-caves.enable", false);
        multiLayerConnectedMinOverlap = Math.max(1, config.getInt("multi-layer-render.connected-caves.min-overlap", 1));
        multiLayerConnectedMaxYDiff = Math.max(0, config.getInt("multi-layer-render.connected-caves.max-y-difference", 8));
        multiLayerConnectedMaxDistance = Math.max(0, config.getInt("multi-layer-render.connected-caves.max-distance", 0));
        multiLayerSkipBlocks = loadMaterialsSoft(config.getStringList("multi-layer-render.layer-skip-blocks"));
        RenderUtil.reloadPassable(multiLayerSkipBlocks);

        useMysql = config.getBoolean("database.mysql.use", false);

        mysqlUseSSL = config.getBoolean("database.mysql.ssl", false);
        mysqlHost = config.getString("database.mysql.host");
        mysqlPort = config.getInt("database.mysql.port");
        mysqlUser = config.getString("database.mysql.username");
        mysqlPassword = config.getString("database.mysql.password");
        mysqlDatabase = config.getString("database.mysql.database");
        mysqlPlayersTableName = config.getString("database.mysql.table-names.players", "nminimap_players");

        playerMarker = config.getString("markers.player-marker", "");

        anotherPlayerMarker = config.getString("markers.another-players-marker", "");
        anotherPlayerMarkerHideGameModes = loadEnumSet(GameMode.class, config.getStringList("markers.another-players-settings.hide-in-game-modes"), "GameMode");
        anotherPlayerMarkerHideInvisibilityPotionEffect = config.getBoolean("markers.another-players-settings.hide-with-invisibility", true);
        anotherPlayerMarkerHidePermission = config.getBoolean("markers.another-players-settings.hide-permission", false);
        anotherPlayerMarkerHideRadiusXZ = config.getDouble("markers.another-players-settings.hide-outside-radius.xz", 0);
        anotherPlayerMarkerHideRadiusY = config.getDouble("markers.another-players-settings.hide-outside-radius.y", 0);

        allowMobRadar = config.getBoolean("markers.mob-radar.enable");
        mobRadarUsePermission = config.getBoolean("markers.mob-radar.use-permission", false);
        mobRadarHideRadiusXZ = config.getDouble("markers.mob-radar.hide-outside-radius.xz", 100);
        mobRadarHideRadiusY = config.getDouble("markers.mob-radar.hide-outside-radius.y", 20);
        mobRadarAllowedEntities = loadEnumSet(EntityType.class, config.getStringList("markers.mob-radar.allowed-mobs"), "EntityType");
        mobRadarDisallowedEntities = loadEnumSet(EntityType.class, config.getStringList("markers.mob-radar.disallowed-mobs"), "EntityType");
        mobRadarUpdateInterval = config.getInt("markers.mob-radar.update-interval", 10);

        mobRadarDefaultMarker = loadMobRadarMarkerSettings(config, "markers.mob-radar.default-marker", "red_marker", true);
        mobRadarEntityIcons.clear();
        {
            var cs = config.getConfigurationSection("markers.mob-radar.mob-markers");
            if (cs != null)
                for (var entityType : cs.getKeys(false)) {
                    try {
                        mobRadarEntityIcons.put(EntityType.valueOf(entityType.toUpperCase(Locale.ROOT)),
                                loadMobRadarMarkerSettings(config, "markers.mob-radar.mob-markers." + entityType, mobRadarDefaultMarker.icon(), mobRadarDefaultMarker.allowRotation()));
                    } catch (IllegalArgumentException ex) {
                        NMinimap.getInstance().getLogger().severe("Unknown EntityType \"" + entityType + "\" in markers.mob-radar.mob-markers!");
                    }
                }
        }


        resourcepackCopyDestinations = config.getStringList("resourcepack.copy-destinations");
        resourcepackZipDestinations = config.getStringList("resourcepack.zip-destinations");
        var legacyCopyDefaults = config.getBoolean("resourcepack.copy-defaults", true);
        resourcepackCopyMarkers = config.getBoolean("resourcepack.copy-markers", legacyCopyDefaults);
        resourcepackCopyFrames = config.getBoolean("resourcepack.copy-frames", legacyCopyDefaults);
        resourcepackCopyShaders = config.getBoolean("resourcepack.copy-shaders", legacyCopyDefaults);

        scaleUsePermission = config.getBoolean("scale.use-permission", false);
        scaleTabCompleteHalf = config.getBoolean("scale.tab-complete-half-scale", true);
        maxScale = config.getDouble("scale.max-scale", 8.0);

        langName = config.getString("language", "en_US");

        defaultEnableBrands = config.getStringList("default-settings.enable-if-brand-is");
        defaultEnableAnyway = config.getBoolean("default-settings.enable-anyway", false);
        defaultScale = MapScale.fromFactorOrDefault(config.getDouble("default-settings.scale", 1.0), MapScale.CLOSE);
        defaultRightSide = config.getString("default-settings.side", "left").equalsIgnoreCase("right");
        defaultRound = config.getString("default-settings.style", "square").equalsIgnoreCase("round");
        defaultEnableMobRadar = config.getBoolean("default-settings.enable-mob-radar", true);

        defaultFrame = config.getString("default-settings.frame", "default");
        if (defaultFrame != null && (defaultFrame.isBlank() || defaultFrame.equalsIgnoreCase("none")))
            defaultFrame = null;

        var modsCompatibilityMode = config.getInt("mods-compatibility.mode", 2);

        if (modsCompatibilityMode == 1) {
            disableModMapAlways = true;
            disableModMapActivated = false;
        } else if (modsCompatibilityMode == 2) {
            disableModMapAlways = false;
            disableModMapActivated = true;
        } else {
            disableModMapAlways = false;
            disableModMapActivated = false;
        }

        enableModVoxelMap = config.getBoolean("mods-compatibility.enable-voxel-map", true);
        enableModXaerosMap = config.getBoolean("mods-compatibility.enable-xaeros-map", true);
        enableModJourneyMap = config.getBoolean("mods-compatibility.enable-journey-map", true);

        allowModRadar = config.getBoolean("mods-compatibility.allow-radar", false);

        packDescription = config.getString("resourcepack.pack-mcmeta.description", "NMinimap pack");
        packEnable1_21_11 = config.getBoolean("resourcepack.pack-mcmeta.overlays.enable-1-21-11", true);
        packEnable26_1 = config.getBoolean("resourcepack.pack-mcmeta.overlays.enable-26-1", true);
        packEnable26_2 = config.getBoolean("resourcepack.pack-mcmeta.overlays.enable-26-2", true);
        packEnable26_3 = config.getBoolean("resourcepack.pack-mcmeta.overlays.enable-26-3", true);
        packEnable26_4 = config.getBoolean("resourcepack.pack-mcmeta.overlays.enable-26-4", true);

        packEnableStitch = config.getBoolean("resourcepack.enable-stitch", true);


        packMcMetaChangeEnabled = config.getBoolean("resourcepack.pack-mcmeta.enable");
        packUseFormats = config.getBoolean("resourcepack.pack-mcmeta.use-formats", false);

        mapPixelSize = Math.max(Math.min(config.getInt("map-pixel-size", 126), 126), 10);

        mapDisplayOffsetX = config.getInt("map-display.offset.x", 60);
        mapDisplayOffsetY = config.getInt("map-display.offset.y", 60);
        mapDisplayScaleAllowed = loadAllowedUiScales(config);
        mapDisplayScaleDefault = loadDefaultUiScale(config);

        var worldBlacklistRegexString = config.getString("disallowed-worlds.regex", "");

        useDisallowedWorldsRegex = !worldBlacklistRegexString.isEmpty();
        if (useDisallowedWorldsRegex) {
            disallowedWorldsRegex = Pattern.compile(worldBlacklistRegexString);
        }

        disallowedWorlds = new HashSet<>(config.getStringList("disallowed-worlds.blacklist"));

        frames = loadFrames(config);

        undergroundLayers = loadUndergroundLayers(config);

        staticMarkers = loadLocationMarkers(config);

        perWorldSettings = loadPerWorldSettings(config);
        PerWorldSettingsUtil.clearCache();

        checkForUpdates = config.getBoolean("updates.check-for-updates", true);

        cacheFolder = new File(plugin.getDataFolder(), "cache");

        cacheFolder.mkdirs();

        Message.load();
    }

    public static int getRequiredMapCount() {
        return (rgbMode && mapPixelSize > 63) ? 4 : 1;
    }

    private static BlockColorProvider loadCustomColorProvider() {
        var plugin = NMinimap.getInstance();
        var colorsDir = new File(plugin.getDataFolder(), "colors");
        var colormapsDir = new File(colorsDir, "colormaps");
        colormapsDir.mkdirs();

        copyDefaults("defaults/colors/blocks.yml", new File(colorsDir, "blocks.yml"), false);
        copyDefaults("defaults/colors/biomes.yml", new File(colorsDir, "biomes.yml"), false);
        copyDefaults("defaults/colors/colormaps/grass.png", new File(colormapsDir, "grass.png"), false);
        copyDefaults("defaults/colors/colormaps/foliage.png", new File(colormapsDir, "foliage.png"), false);
        copyDefaults("defaults/colors/colormaps/dry_foliage.png", new File(colormapsDir, "dry_foliage.png"), false);

        try {
            var provider = CustomBlockColorProvider.load(colorsDir, plugin.getLogger());
            plugin.getLogger().info("Loaded custom block colors (" + provider.getRuleCount() + " block rules, id=" + provider.id() + ")");
            return provider;
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to load custom block colors, falling back to vanilla: " + ex.getMessage());
            return VanillaBlockColorProvider.INSTANCE;
        }
    }

    public static String getResourceAsString(String resourcePath) {
        try (InputStream in = NMinimap.getInstance().getResource(resourcePath.replace('\\', '/'));) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void migrateLegacyCopyDefaults() {
        if (!config.contains("resourcepack.copy-defaults"))
            return;

        boolean legacy = config.getBoolean("resourcepack.copy-defaults");
        for (var key : new String[]{"resourcepack.copy-markers", "resourcepack.copy-shaders"}) {
            if (!config.contains(key))
                config.set(key, legacy);
        }
    }

    private static void migrateLegacyMapDisplayScale() {
        if (!config.contains("map-display.scale") || config.isConfigurationSection("map-display.scale"))
            return;

        var legacy = config.getString("map-display.scale");
        config.set("map-display.scale", null);
        if (legacy != null && !legacy.isBlank()) {
            try {
                config.set("map-display.scale.default", Integer.parseInt(legacy.trim()));
            } catch (NumberFormatException ex) {
                config.set("map-display.scale.default", legacy.trim());
            }
        }
    }

    private static List<Integer> loadAllowedUiScales(FileConfiguration config) {
        if (!config.contains("map-display.scale.allowed"))
            return List.of(1, 2, 4, 6, 8);

        var raw = config.getList("map-display.scale.allowed");
        if (raw == null)
            return List.of(1, 2, 4, 6, 8);

        var logger = NMinimap.getInstance().getLogger();
        var result = new LinkedHashSet<Integer>();
        for (var entry : raw) {
            if (entry == null)
                continue;
            var str = entry.toString().trim();
            if (str.equalsIgnoreCase("auto"))
                continue;
            try {
                int value = entry instanceof Number n ? n.intValue() : Integer.parseInt(str);
                if (value >= 1 && value <= 16) {
                    result.add(value);
                } else {
                    logger.warning("Ignoring out-of-range value '" + str + "' in map-display.scale.allowed (must be 1..16)");
                }
            } catch (NumberFormatException ex) {
                logger.warning("Ignoring invalid value '" + str + "' in map-display.scale.allowed (must be an integer 1..16)");
            }
        }
        return List.copyOf(result);
    }

    private static int loadDefaultUiScale(FileConfiguration config) {
        var raw = config.getString("map-display.scale.default", "auto");
        if (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("auto"))
            return 0;

        var logger = NMinimap.getInstance().getLogger();
        try {
            int value = Integer.parseInt(raw.trim());
            if (value >= 1 && value <= 16) {
                if (!mapDisplayScaleAllowed.isEmpty() && !mapDisplayScaleAllowed.contains(value)) {
                    logger.warning("map-display.scale.default (" + value + ") is not in map-display.scale.allowed");
                }
                return value;
            }
        } catch (NumberFormatException ignored) {
        }

        logger.warning("Invalid map-display.scale.default '" + raw + "', falling back to auto");
        return 0;
    }

    public static boolean isUiScaleAllowed(int uiScale) {
        return uiScale == 0 || mapDisplayScaleAllowed.contains(uiScale);
    }

    public static String formatAllowedUiScales() {
        var parts = new ArrayList<String>(mapDisplayScaleAllowed.size() + 1);
        parts.add("auto");
        for (var value : mapDisplayScaleAllowed)
            parts.add(String.valueOf(value));
        return String.join(", ", parts);
    }

    public static void copyDefaults(String resourcePath, File dest, boolean force) {
        if (dest.exists()) {
            if (!force)
                return;
            dest.delete();
        }
        dest.getParentFile().mkdirs();
        try (InputStream in = NMinimap.getInstance().getResource(resourcePath.replace('\\', '/')); OutputStream out = new FileOutputStream(dest);) {
            if (in == null) {
                throw new IllegalArgumentException("The embedded resource '" + resourcePath + "' cannot be found in " + resourcePath);
            }
            byte[] buf = new byte[1024];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        } catch (IOException ex) {
            throw new RuntimeException(ex);
        }
    }

    public static int[] getMarkerSize(String marker) {
        var width = config.getInt("markers.sizes." + marker + ".width", -999);
        var height = config.getInt("markers.sizes." + marker + ".height", -999);

        return (height == -999 || width == -999) ? null : new int[]{width, height};
    }

    public static boolean getMarkerKeepUpright(String marker) {
        return config.getBoolean("markers.sizes." + marker + ".keep-upright", false);
    }

    public static List<File> getResourcepackCopyDestinationFiles() {
        return resourcepackCopyDestinations.stream().map(i -> Path.of(i).isAbsolute() ? new File(i) : new File(NMinimap.getInstance().getDataFolder().getParentFile(), i)).toList();
    }

    public static List<File> getResourcepackZipDestinationFiles() {
        return resourcepackZipDestinations.stream().map(i -> Path.of(i).isAbsolute() ? new File(i) : new File(NMinimap.getInstance().getDataFolder().getParentFile(), i)).toList();
    }

    public static void validateConfig() {
        if (!playerMarker.isEmpty())
            keepUprightForPlayerMarker = getMarkerKeepUpright(playerMarker);

        var markerManager = NMinimap.getInstance().getMarkerManager();

        staticMarkers.removeIf((marker) -> {
            if (!markerManager.hasMarker(marker.marker().getIcon())) {
                NMinimap.getInstance().getLogger().severe("Icon " + marker.marker().getIcon() + " is not found for static marker " + marker.name() + "!");
                return true;
            }
            if (Bukkit.getWorld(marker.world()) == null)
                NMinimap.getInstance().getLogger().warning("World " + marker.world() + " for static marker " + marker.name() + " is not loaded. The marker will appear once the world is loaded");
            return false;
        });

        new HashSet<>(mobRadarEntityIcons.entrySet()).forEach((marker) -> {
            if (markerManager.hasMarker(marker.getValue().icon()))
                return;
            NMinimap.getInstance().getLogger().severe("Icon " + marker.getValue().icon() + " is not found for entity " + marker.getKey() + "!");
            mobRadarEntityIcons.remove(marker.getKey());
        });

        if (!markerManager.hasMarker(mobRadarDefaultMarker.icon())) {
            NMinimap.getInstance().getLogger().severe("Icon " + mobRadarDefaultMarker.icon() + " is not found for mob-radar!");
        }

        if (defaultFrame != null) {
            var matched = NMinimap.getInstance().getFrameManager().getFrame(defaultFrame);
            if (matched == null) {
                NMinimap.getInstance().getLogger().severe("Default frame \"" + defaultFrame + "\" is not found!");
                defaultFrame = null;
            } else {
                defaultFrame = matched.name();
            }
        }
    }

    public static MobRadarMarkerSettings getMobRadarMarker(EntityType type) {
        return mobRadarEntityIcons.getOrDefault(type, mobRadarDefaultMarker);
    }

    private static <E extends Enum<E>> Set<E> loadEnumSet(Class<E> enumClass, List<String> values, String typeName) {
        Set<E> set = EnumSet.noneOf(enumClass);
        for (String value : values) {
            try {
                set.add(Enum.valueOf(enumClass, value.toUpperCase()));
            } catch (IllegalArgumentException ex) {
                NMinimap.getInstance().getLogger().severe("Unknown " + typeName + " \"" + value + "\" in config!");
            }
        }
        return set;
    }

    /** Ignores materials missing on this server version (e.g. newer leaves). */
    private static Set<Material> loadMaterialsSoft(List<String> values) {
        Set<Material> set = EnumSet.noneOf(Material.class);
        for (String value : values) {
            try {
                set.add(Material.valueOf(value.toUpperCase()));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return set;
    }

    private static MobRadarMarkerSettings loadMobRadarMarkerSettings(FileConfiguration config, String path, String defaultIcon, boolean defaultAllowRotation) {
        if (config.isConfigurationSection(path)) {
            return new MobRadarMarkerSettings(
                    config.getString(path + ".icon", defaultIcon),
                    config.getBoolean(path + ".allow-rotation", defaultAllowRotation)
            );
        }
        return new MobRadarMarkerSettings(config.getString(path, defaultIcon), defaultAllowRotation);
    }

    private static List<StaticMarker> loadLocationMarkers(FileConfiguration config) {
        var cs = config.getConfigurationSection("static-markers");
        if (cs == null)
            return Lists.newArrayList();

        List<StaticMarker> list = new ArrayList<>();

        for (var i : cs.getKeys(false)) {
            list.add(new StaticMarker(
                    new LocationMarker(
                            config.getString("static-markers." + i + ".icon"),
                            new Location(
                                    Bukkit.getWorld(config.getString("static-markers." + i + ".world", "world")),
                                    config.getInt("static-markers." + i + ".x", 0),
                                    config.getInt("static-markers." + i + ".y", 0),
                                    config.getInt("static-markers." + i + ".z", 0),
                                    (float) config.getDouble("static-markers." + i + ".yaw", 0),
                                    (float) config.getDouble("static-markers." + i + ".pitch", 0)
                            )),
                    i,
                    config.getString("static-markers." + i + ".world", "world")));
        }

        return list;
    }

    private static Map<String, FrameDefinition> loadFrames(FileConfiguration config) {
        var cs = config.getConfigurationSection("frames");
        Map<String, FrameDefinition> result = new LinkedHashMap<>();
        if (cs == null)
            return result;

        for (var name : cs.getKeys(false)) {
            var path = "frames." + name;
            result.put(name, new FrameDefinition(
                    name,
                    config.getBoolean(path + ".use-permission", false),
                    loadFrameLayers(config, path + ".square.layers", name, false),
                    loadFrameLayers(config, path + ".round.layers", name, true)
            ));
        }
        return result;
    }

    private static List<FrameLayerDefinition> loadFrameLayers(FileConfiguration config, String path, String frameName, boolean defaultRound) {
        List<FrameLayerDefinition> layers = new ArrayList<>();
        for (var raw : config.getMapList(path)) {
            var textureObj = raw.get("texture");
            if (textureObj == null || textureObj.toString().isBlank()) {
                NMinimap.getInstance().getLogger().severe("Frame \"" + frameName + "\" has a layer without a texture!");
                continue;
            }
            var texture = textureObj.toString();

            Boolean isRound = parseLayerRound(raw.containsKey("type") ? String.valueOf(raw.get("type")) : null, defaultRound);
            if (isRound == null) {
                NMinimap.getInstance().getLogger().severe("Unknown frame layer type \"" + raw.get("type") + "\" in frame \"" + frameName + "\"!");
                continue;
            }

            int offsetX = 0;
            int offsetY = 0;
            var offset = raw.get("offset");
            if (offset instanceof Map<?, ?> offsetMap) {
                offsetX = Math.max(-127, Math.min(127, mapInt(offsetMap, "x", 0)));
                offsetY = Math.max(-127, Math.min(127, mapInt(offsetMap, "y", 0)));
            }

            Integer zIndex = null;
            if (raw.containsKey("z-index"))
                zIndex = Math.max(0, Math.min(255, mapInt(raw, "z-index", 128)));

            layers.add(new FrameLayerDefinition(
                    texture,
                    isRound,
                    mapBoolean(raw, "rotate-with-player", false),
                    mapBoolean(raw, "inverse-rotation", false),
                    mapBoolean(raw, "preserve-center", false),
                    Math.max(0, Math.min(255, mapInt(raw, "inset", 0))),
                    offsetX,
                    offsetY,
                    zIndex
            ));
        }
        return layers;
    }

    private static int mapInt(Map<?, ?> map, String key, int def) {
        var value = map.get(key);
        if (value instanceof Number number)
            return number.intValue();
        if (value != null) {
            try {
                return Integer.parseInt(value.toString());
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static Boolean parseLayerRound(String value, boolean fallback) {
        if (value == null || value.isBlank())
            return fallback;
        if (value.equalsIgnoreCase("round"))
            return true;
        if (value.equalsIgnoreCase("square"))
            return false;
        return null;
    }

    private static boolean mapBoolean(Map<?, ?> map, String key, boolean def) {
        var value = map.get(key);
        if (value instanceof Boolean bool)
            return bool;
        if (value != null)
            return Boolean.parseBoolean(value.toString());
        return def;
    }

    private static List<UndergroundLayer> loadUndergroundLayers(FileConfiguration config) {
        var cs = config.getConfigurationSection("underground-layers");
        if (cs == null)
            return Lists.newArrayList();

        List<UndergroundLayer> list = new ArrayList<>();
        for (var key : cs.getKeys(false)) {
            List<String> regions = config.getStringList("underground-layers." + key + ".wg-regions");
            list.add(new UndergroundLayer(
                    key,
                    regions,
                    config.getInt("underground-layers." + key + ".render-from-y", 64),
                    config.getInt("underground-layers." + key + ".priority", 0),
                    (float) config.getDouble("underground-layers." + key + ".darken", 0.5)
            ));
        }
        return list;
    }

    private static List<PerWorldSettings> loadPerWorldSettings(FileConfiguration config) {
        var cs = config.getConfigurationSection("per-world-settings");
        if (cs == null)
            return Lists.newArrayList();

        List<PerWorldSettings> list = new ArrayList<>();
        for (var key : cs.getKeys(false)) {
            var path = "per-world-settings." + key;
            var regexString = config.getString(path + ".regex", "");
            Pattern regex = null;
            if (regexString != null && !regexString.isEmpty()) {
                regex = Pattern.compile(regexString);
            }

            Set<Material> ceilingBlocks = null;
            if (config.contains(path + ".ceiling-blocks")) {
                ceilingBlocks = loadEnumSet(Material.class, config.getStringList(path + ".ceiling-blocks"), "Material");
            }

            WaterRenderingSettings worldWater = null;
            if (config.isConfigurationSection(path + ".water-rendering")) {
                worldWater = loadWaterRendering(config, path + ".water-rendering", waterRendering);
            }

            list.add(new PerWorldSettings(
                    key,
                    config.contains(path + ".max-y") ? config.getInt(path + ".max-y") : null,
                    config.contains(path + ".min-y") ? config.getInt(path + ".min-y") : null,
                    config.contains(path + ".skip-ceiling") ? config.getBoolean(path + ".skip-ceiling") : null,
                    config.contains(path + ".allow-file-cache") ? config.getBoolean(path + ".allow-file-cache", true) : null,
                    ceilingBlocks,
                    new HashSet<>(config.getStringList(path + ".worlds")),
                    regex,
                    worldWater
            ));
        }
        return list;
    }

    private static WaterRenderingSettings loadWaterRendering(FileConfiguration config, String path,
                                                             WaterRenderingSettings fallback) {
        var modeRaw = config.getString(path + ".mode");
        var mode = fallback.mode();
        if (modeRaw != null) {
            try {
                mode = WaterRenderingSettings.Mode.valueOf(modeRaw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                NMinimap.getInstance().getLogger().warning("Invalid water-rendering mode '" + modeRaw + "' at " + path
                        + ", using " + mode.name().toLowerCase(Locale.ROOT));
            }
        }
        return new WaterRenderingSettings(
                mode,
                (float) config.getDouble(path + ".min-opacity", fallback.minOpacity()),
                (float) config.getDouble(path + ".max-opacity", fallback.maxOpacity()),
                config.getInt(path + ".depth-for-max-opacity", fallback.depthForMaxOpacity()),
                config.getInt(path + ".max-sampled-depth", fallback.maxSampledDepth()),
                (float) config.getDouble(path + ".underwater-darken", fallback.underwaterDarken()),
                config.getBoolean(path + ".checkerboard", fallback.checkerboard())
        );
    }

    private static long parseSize(String raw) {
        var str = raw.toLowerCase();
        return Long.parseLong(str.replaceAll("\\D+", ""))
                * ((long) Math.pow(1024,
                str.endsWith("g") ? 3 :
                        (str.endsWith("m") ? 2 :
                                (str.endsWith("k") ? 1 : 0)
                        )
        ));
    }

    public static boolean isInRadius(Location loc, Location loc2, double radiusXZ, double radiusY) {
        return (
                radiusXZ == 0 ||
                        Math.sqrt(NumberConversions.square(loc.getX() - loc2.getX())
                                + NumberConversions.square(loc.getZ() - loc.getZ())) < radiusXZ)
                &&
                (radiusY == 0 || Math.sqrt(NumberConversions.square(loc.getY() - loc2.getY())) < radiusY);

    }
}
