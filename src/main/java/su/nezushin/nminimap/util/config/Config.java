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

    private static final List<String> CONFIG_IGNORED_SECTIONS = List.of(
            "worlds.overrides",
            "worlds.underground-layers.layers"
    );

    private static final List<String> MARKERS_IGNORED_SECTIONS = List.of(
            "static",
            "icons",
            "mob-radar.mob-markers"
    );

    public static FileConfiguration config;
    public static FileConfiguration markersConfig;
    public static FileConfiguration framesConfig;

    public static int mapId, maxRenderThreads = 30, mysqlPort, mapRenderInterval, mapPixelSize = 40, wgRegionUpdateInterval, mobRadarUpdateInterval,
            mapDisplayOffsetX = 60, mapDisplayOffsetY = 60, mapDisplayScaleDefault = 0,
            multiLayerMaxLayers = 4, multiLayerMinAirGap = 1, multiLayerDarkenDistance = 32,
            multiLayerConnectedMinOverlap = 1, multiLayerConnectedMaxYDiff = 8, multiLayerConnectedMaxDistance = 0,
            biomeBlendRadius = 2;

    public static List<Integer> mapDisplayScaleAllowed = List.of(1, 2, 4, 6, 8);

    public static double maxScale = 8.0;

    public static MapScale defaultScale = MapScale.CLOSE;

    public static float multiLayerDarkenMin = 0.5f, multiLayerDarkenMax = 1.0f;

    public static boolean allowFileCache = true, useMysql = false, mysqlUseSSL = true,
            resourcepackCopyMarkers = true, resourcepackCopyFrames = true, resourcepackCopyShaders = true,
            scaleUsePermission, scaleTabCompleteHalf = false, defaultEnableAnyway, defaultRightSide, defaultRound, defaultEnableMobRadar, renderNewChunks, disableModMapActivated,
            disableModMapAlways, enableModVoxelMap, enableModXaerosMap, enableModJourneyMap, skipCeiling, allowModRadar,
            packEnable1_21_11, packEnable26_1, packEnable26_2, packEnable26_3, packEnable26_4, packEnableStitch, packMcMetaChangeEnabled, checkForUpdates, cacheValidateWorlds, packUseFormats, cacheDeleteIfReadFailed, cacheReRenderWhenConfigChanged = true,
            useDisallowedWorldsRegex, anotherPlayerMarkerHideInvisibilityPotionEffect, anotherPlayerMarkerHidePermission, allowMobRadar, mobRadarUsePermission,
            commandPermissionUse, commandPermissionApplyToMinimap, keepUprightForPlayerMarker, rgbMode = true,
            multiLayerConnectedCaves = false;

    public static volatile BlockColorProvider blockColorProvider = VanillaBlockColorProvider.INSTANCE;

    public static WaterRenderingSettings waterRendering = WaterRenderingSettings.DEFAULT_VANILLA;

    public static long availableDiskSpaceThreshold = 10L * 1024L * 1024L * 1024L,
            availableRamThreshold = 1L * 1024L * 1024L * 1024L,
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
        var dataFolder = plugin.getDataFolder();
        var configFile = new File(dataFolder, "config.yml");
        var markersFile = new File(dataFolder, "markers.yml");
        var framesFile = new File(dataFolder, "frames.yml");

        boolean migratedFromV1 = false;

        if (!configFile.exists()) {
            copyDefaults("config.yml", configFile, false);
            config = YamlConfiguration.loadConfiguration(configFile);

            if (!ChunkLoadingUtil.isPaper()) {
                config.set("performance.max-render-threads", 1);
                config.set("display.scale.max", 2);
                try {
                    config.save(configFile);
                    ConfigUpdater.update(plugin, "config.yml", configFile, config, CONFIG_IGNORED_SECTIONS);
                    config = YamlConfiguration.loadConfiguration(configFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
        } else {
            config = YamlConfiguration.loadConfiguration(configFile);

            if (ConfigMigrator.isLegacyV1(config)) {
                migratedFromV1 = true;
                try {
                    var backup = ConfigMigrator.backupLegacyConfig(configFile);
                    plugin.getLogger().info("Detected legacy v1 config.yml. Backed up to " + backup.getName()
                            + " and migrating to v2 layout (config.yml, markers.yml, frames.yml)...");

                    var migrated = ConfigMigrator.migrateV1(config);

                    migrated.config().save(configFile);
                    ConfigUpdater.update(plugin, "config.yml", configFile, migrated.config(), CONFIG_IGNORED_SECTIONS);
                    config = YamlConfiguration.loadConfiguration(configFile);

                    if (!markersFile.exists()) {
                        if (migrated.markers().getKeys(false).isEmpty()) {
                            copyDefaults("markers.yml", markersFile, false);
                        } else {
                            migrated.markers().save(markersFile);
                            ConfigUpdater.update(plugin, "markers.yml", markersFile, migrated.markers(), MARKERS_IGNORED_SECTIONS);
                        }
                    } else {
                        plugin.getLogger().warning("markers.yml already exists; skipping markers migration from legacy config.yml.");
                    }

                    if (!framesFile.exists()) {
                        if (migrated.frames().getKeys(false).isEmpty()) {
                            copyDefaults("frames.yml", framesFile, false);
                        } else {
                            migrated.frames().save(framesFile);
                            ConfigUpdater.update(plugin, "frames.yml", framesFile, migrated.frames(), "frames");
                        }
                    } else {
                        plugin.getLogger().warning("frames.yml already exists; skipping frames migration from legacy config.yml.");
                    }

                    plugin.getLogger().info("Config migration to v2 completed.");
                } catch (IOException ex) {
                    throw new RuntimeException("Failed to migrate legacy config.yml to v2", ex);
                }
            } else if (config.getBoolean("general.allow-config-updates", true)) {
                try {
                    ConfigUpdater.update(plugin, "config.yml", configFile, config, CONFIG_IGNORED_SECTIONS);
                    config = YamlConfiguration.loadConfiguration(configFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
        }

        boolean allowConfigUpdates = config.getBoolean("general.allow-config-updates", true);

        if (!markersFile.exists()) {
            copyDefaults("markers.yml", markersFile, false);
            markersConfig = YamlConfiguration.loadConfiguration(markersFile);
        } else {
            markersConfig = YamlConfiguration.loadConfiguration(markersFile);
            if (!migratedFromV1 && allowConfigUpdates) {
                try {
                    ConfigUpdater.update(plugin, "markers.yml", markersFile, markersConfig, MARKERS_IGNORED_SECTIONS);
                    markersConfig = YamlConfiguration.loadConfiguration(markersFile);
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            }
        }

        if (!framesFile.exists()) {
            copyDefaults("frames.yml", framesFile, false);
        }
        framesConfig = YamlConfiguration.loadConfiguration(framesFile);

        // General
        langName = config.getString("general.language", "en_US");
        checkForUpdates = config.getBoolean("general.check-for-updates", true);
        commandPermissionUse = config.getBoolean("general.commands.require-permission", false);
        commandPermissionApplyToMinimap = config.getBoolean("general.commands.disable-minimap-without-permission", false);

        // Display & HUD
        mapPixelSize = Math.max(Math.min(config.getInt("display.pixel-size", 126), 126), 10);
        mapDisplayOffsetX = config.getInt("display.offset.x", 60);
        mapDisplayOffsetY = config.getInt("display.offset.y", 60);
        maxScale = config.getDouble("display.scale.max", 8.0);
        scaleTabCompleteHalf = config.getBoolean("display.scale.tab-complete-half", false);
        scaleUsePermission = config.getBoolean("display.scale.require-permission", false);
        mapDisplayScaleAllowed = loadAllowedUiScales(config);

        // Player defaults
        defaultEnableAnyway = config.getBoolean("player-defaults.auto-enable.always", false);
        defaultEnableBrands = config.getStringList("player-defaults.auto-enable.brands");
        defaultRightSide = config.getString("player-defaults.side", "left").equalsIgnoreCase("right");
        defaultRound = config.getString("player-defaults.style", "square").equalsIgnoreCase("round");
        defaultFrame = config.getString("player-defaults.frame", "default");
        if (defaultFrame != null && (defaultFrame.isBlank() || defaultFrame.equalsIgnoreCase("none")))
            defaultFrame = null;
        defaultScale = MapScale.fromFactorOrDefault(config.getDouble("player-defaults.scale", 1.0), MapScale.CLOSE);
        mapDisplayScaleDefault = loadDefaultUiScale(config);
        defaultEnableMobRadar = config.getBoolean("player-defaults.mob-radar", true);

        // Rendering
        mapId = config.getInt("rendering.map-id", 2000000000);
        rgbMode = config.getBoolean("rendering.rgb-mode", true);
        blockColorProvider = loadCustomColorProvider();
        skipCeiling = config.getBoolean("rendering.skip-ceiling", true);
        biomeBlendRadius = Math.max(0, Math.min(7, config.getInt("rendering.biome-blend-radius", 2)));
        waterRendering = loadWaterRendering(config, "rendering.water", WaterRenderingSettings.DEFAULT_VANILLA);

        multiLayerMaxLayers = Math.max(1, config.getInt("rendering.multi-layer.max-layers", 4));
        multiLayerMinAirGap = Math.max(1, config.getInt("rendering.multi-layer.min-air-gap", 1));
        multiLayerDarkenMin = (float) Math.min(1.0, Math.max(0.0, config.getDouble("rendering.multi-layer.darken.min", 0.5)));
        multiLayerDarkenMax = (float) Math.min(1.0, Math.max(0.0, config.getDouble("rendering.multi-layer.darken.max", 1.0)));
        multiLayerDarkenDistance = Math.max(0, config.getInt("rendering.multi-layer.darken.distance", 32));
        multiLayerConnectedCaves = config.getBoolean("rendering.multi-layer.connected-caves.enabled", false);
        multiLayerConnectedMinOverlap = Math.max(1, config.getInt("rendering.multi-layer.connected-caves.min-overlap", 1));
        multiLayerConnectedMaxYDiff = Math.max(0, config.getInt("rendering.multi-layer.connected-caves.max-y-difference", 8));
        multiLayerConnectedMaxDistance = Math.max(0, config.getInt("rendering.multi-layer.connected-caves.max-distance", 0));
        multiLayerSkipBlocks = loadMaterialsSoft(config.getStringList("rendering.multi-layer.skip-blocks"));
        RenderUtil.reloadPassable(multiLayerSkipBlocks);

        // Worlds & regions
        var worldBlacklistRegexString = config.getString("worlds.disabled.regex", "");
        useDisallowedWorldsRegex = worldBlacklistRegexString != null && !worldBlacklistRegexString.isEmpty();
        if (useDisallowedWorldsRegex) {
            disallowedWorldsRegex = Pattern.compile(worldBlacklistRegexString);
        } else {
            disallowedWorldsRegex = null;
        }
        disallowedWorlds = new HashSet<>(config.getStringList("worlds.disabled.names"));
        perWorldSettings = loadPerWorldSettings(config);
        PerWorldSettingsUtil.clearCache();
        wgRegionUpdateInterval = config.getInt("worlds.underground-layers.update-interval", 10);
        undergroundLayers = loadUndergroundLayers(config);

        // Resource pack
        resourcepackCopyMarkers = config.getBoolean("resourcepack.copy-defaults.markers", true);
        resourcepackCopyFrames = config.getBoolean("resourcepack.copy-defaults.frames", true);
        resourcepackCopyShaders = config.getBoolean("resourcepack.copy-defaults.shaders", true);
        packEnableStitch = config.getBoolean("resourcepack.enable-stitch", true);
        resourcepackCopyDestinations = config.getStringList("resourcepack.output.copy-to");
        resourcepackZipDestinations = config.getStringList("resourcepack.output.zip-to");
        packMcMetaChangeEnabled = config.getBoolean("resourcepack.pack-mcmeta.enabled", true);
        packDescription = config.getString("resourcepack.pack-mcmeta.description", "NMinimap pack");
        packUseFormats = config.getBoolean("resourcepack.pack-mcmeta.include-legacy-formats", false);
        packEnable1_21_11 = config.getBoolean("resourcepack.pack-mcmeta.overlays.v1-21-11", true);
        packEnable26_1 = config.getBoolean("resourcepack.pack-mcmeta.overlays.v26-1", true);
        packEnable26_2 = config.getBoolean("resourcepack.pack-mcmeta.overlays.v26-2", true);
        packEnable26_3 = config.getBoolean("resourcepack.pack-mcmeta.overlays.v26-3", true);
        packEnable26_4 = config.getBoolean("resourcepack.pack-mcmeta.overlays.v26-4", true);

        // Client minimap mods compatibility
        loadModsCompatibilityMode(config.getString("mods-compatibility.mode", "always-disable"));
        allowModRadar = config.getBoolean("mods-compatibility.allow-radar", false);
        enableModVoxelMap = config.getBoolean("mods-compatibility.mods.voxel-map", true);
        enableModXaerosMap = config.getBoolean("mods-compatibility.mods.xaeros-minimap", true);
        enableModJourneyMap = config.getBoolean("mods-compatibility.mods.journey-map", true);

        // Performance & caching
        maxRenderThreads = config.getInt("performance.max-render-threads", 30);
        mapRenderInterval = config.getInt("performance.player-render-interval", 1);
        availableRamThreshold = parseSize(config.getString("performance.min-free-ram", "1G"));
        availableDiskSpaceThreshold = parseSize(config.getString("performance.min-free-disk", "10G"));
        allowFileCache = config.getBoolean("performance.cache.enabled", true);
        renderNewChunks = config.getBoolean("performance.cache.render-new-chunks", false);
        cacheLoadDelay = config.getInt("performance.cache.load-delay", 20);
        cacheValidateWorlds = config.getBoolean("performance.cache.validate-worlds", false);
        cacheDeleteIfReadFailed = config.getBoolean("performance.cache.delete-corrupted", true);
        cacheReRenderWhenConfigChanged = config.getBoolean("performance.cache.re-render-on-config-change", true);

        // Database
        var dbType = config.getString("database.type", "sqlite");
        if (dbType != null && dbType.trim().equalsIgnoreCase("mysql")) {
            useMysql = true;
        } else {
            if (dbType != null && !dbType.trim().equalsIgnoreCase("sqlite")) {
                plugin.getLogger().warning("Unknown database.type '" + dbType + "', falling back to sqlite");
            }
            useMysql = false;
        }
        mysqlHost = config.getString("database.mysql.host", "127.0.0.1");
        mysqlPort = config.getInt("database.mysql.port", 3306);
        mysqlDatabase = config.getString("database.mysql.database", "storage");
        mysqlUser = config.getString("database.mysql.username", "root");
        mysqlPassword = config.getString("database.mysql.password", "root");
        mysqlUseSSL = config.getBoolean("database.mysql.ssl", true);
        mysqlPlayersTableName = config.getString("database.mysql.tables.players", "nminimap_players");

        // Markers (markers.yml)
        playerMarker = markersConfig.getString("player.icon", "");

        anotherPlayerMarker = markersConfig.getString("other-players.icon", "");
        anotherPlayerMarkerHideGameModes = loadEnumSet(GameMode.class, markersConfig.getStringList("other-players.hide-in-game-modes"), "GameMode");
        anotherPlayerMarkerHideInvisibilityPotionEffect = markersConfig.getBoolean("other-players.hide-when-invisible", true);
        anotherPlayerMarkerHidePermission = markersConfig.getBoolean("other-players.hide-with-permission", false);
        anotherPlayerMarkerHideRadiusXZ = markersConfig.getDouble("other-players.max-distance.xz", 0);
        anotherPlayerMarkerHideRadiusY = markersConfig.getDouble("other-players.max-distance.y", 0);

        allowMobRadar = markersConfig.getBoolean("mob-radar.enabled", true);
        mobRadarUsePermission = markersConfig.getBoolean("mob-radar.require-permission", false);
        mobRadarUpdateInterval = markersConfig.getInt("mob-radar.update-interval", 10);
        mobRadarHideRadiusXZ = markersConfig.getDouble("mob-radar.max-distance.xz", 200);
        mobRadarHideRadiusY = markersConfig.getDouble("mob-radar.max-distance.y", 30);
        mobRadarAllowedEntities = loadEnumSet(EntityType.class, markersConfig.getStringList("mob-radar.allowed-mobs"), "EntityType");
        mobRadarDisallowedEntities = loadEnumSet(EntityType.class, markersConfig.getStringList("mob-radar.disallowed-mobs"), "EntityType");

        mobRadarDefaultMarker = loadMobRadarMarkerSettings(markersConfig, "mob-radar.default-marker", "red_marker", true);
        mobRadarEntityIcons.clear();
        {
            var cs = markersConfig.getConfigurationSection("mob-radar.mob-markers");
            if (cs != null)
                for (var entityType : cs.getKeys(false)) {
                    try {
                        mobRadarEntityIcons.put(EntityType.valueOf(entityType.toUpperCase(Locale.ROOT)),
                                loadMobRadarMarkerSettings(markersConfig, "mob-radar.mob-markers." + entityType, mobRadarDefaultMarker.icon(), mobRadarDefaultMarker.allowRotation()));
                    } catch (IllegalArgumentException ex) {
                        plugin.getLogger().severe("Unknown EntityType \"" + entityType + "\" in markers.yml (mob-radar.mob-markers)!");
                    }
                }
        }

        staticMarkers = loadLocationMarkers(markersConfig);

        // Frames (frames.yml)
        frames = loadFrames(framesConfig);

        cacheFolder = new File(dataFolder, "cache");
        cacheFolder.mkdirs();

        Message.load();
    }

    private static void loadModsCompatibilityMode(String rawMode) {
        var mode = rawMode == null ? "always-disable" : rawMode.trim().toLowerCase(Locale.ROOT);
        switch (mode) {
            case "always-disable", "always", "1" -> {
                disableModMapAlways = true;
                disableModMapActivated = false;
            }
            case "disable-when-active", "when-active", "2" -> {
                disableModMapAlways = false;
                disableModMapActivated = true;
            }
            case "allow", "none", "3" -> {
                disableModMapAlways = false;
                disableModMapActivated = false;
            }
            default -> {
                NMinimap.getInstance().getLogger().warning("Invalid mods-compatibility.mode '" + rawMode
                        + "', expected always-disable, disable-when-active, or allow. Falling back to disable-when-active.");
                disableModMapAlways = false;
                disableModMapActivated = true;
            }
        }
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

    private static List<Integer> loadAllowedUiScales(FileConfiguration config) {
        if (!config.contains("display.ui-scale.allowed"))
            return List.of(1, 2, 4, 6, 8);

        var raw = config.getList("display.ui-scale.allowed");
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
                    logger.warning("Ignoring out-of-range value '" + str + "' in display.ui-scale.allowed (must be 1..16)");
                }
            } catch (NumberFormatException ex) {
                logger.warning("Ignoring invalid value '" + str + "' in display.ui-scale.allowed (must be an integer 1..16)");
            }
        }
        return List.copyOf(result);
    }

    private static int loadDefaultUiScale(FileConfiguration config) {
        var raw = config.getString("player-defaults.ui-scale", "auto");
        if (raw == null || raw.isBlank() || raw.trim().equalsIgnoreCase("auto"))
            return 0;

        var logger = NMinimap.getInstance().getLogger();
        try {
            int value = Integer.parseInt(raw.trim());
            if (value >= 1 && value <= 16) {
                if (!mapDisplayScaleAllowed.isEmpty() && !mapDisplayScaleAllowed.contains(value)) {
                    logger.warning("player-defaults.ui-scale (" + value + ") is not in display.ui-scale.allowed");
                }
                return value;
            }
        } catch (NumberFormatException ignored) {
        }

        logger.warning("Invalid player-defaults.ui-scale '" + raw + "', falling back to auto");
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
        if (markersConfig == null)
            return null;
        var width = markersConfig.getInt("icons." + marker + ".width", -999);
        var height = markersConfig.getInt("icons." + marker + ".height", -999);

        return (height == -999 || width == -999) ? null : new int[]{width, height};
    }

    public static boolean getMarkerKeepUpright(String marker) {
        return markersConfig != null && markersConfig.getBoolean("icons." + marker + ".keep-upright", false);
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
                set.add(Enum.valueOf(enumClass, value.toUpperCase(Locale.ROOT)));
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
                set.add(Material.valueOf(value.toUpperCase(Locale.ROOT)));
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

    private static List<StaticMarker> loadLocationMarkers(FileConfiguration markersConfig) {
        var cs = markersConfig.getConfigurationSection("static");
        if (cs == null)
            return Lists.newArrayList();

        List<StaticMarker> list = new ArrayList<>();

        for (var i : cs.getKeys(false)) {
            var path = "static." + i;
            var worldName = markersConfig.getString(path + ".world", "world");
            list.add(new StaticMarker(
                    new LocationMarker(
                            markersConfig.getString(path + ".icon"),
                            new Location(
                                    Bukkit.getWorld(worldName),
                                    markersConfig.getInt(path + ".x", 0),
                                    markersConfig.getInt(path + ".y", 0),
                                    markersConfig.getInt(path + ".z", 0),
                                    (float) markersConfig.getDouble(path + ".yaw", 0),
                                    (float) markersConfig.getDouble(path + ".pitch", 0)
                            )),
                    i,
                    worldName));
        }

        return list;
    }

    private static Map<String, FrameDefinition> loadFrames(FileConfiguration framesConfig) {
        var cs = framesConfig.getConfigurationSection("frames");
        Map<String, FrameDefinition> result = new LinkedHashMap<>();
        if (cs == null)
            return result;

        for (var name : cs.getKeys(false)) {
            var path = "frames." + name;
            boolean requirePermission = framesConfig.contains(path + ".require-permission")
                    ? framesConfig.getBoolean(path + ".require-permission", false)
                    : framesConfig.getBoolean(path + ".use-permission", false);
            result.put(name, new FrameDefinition(
                    name,
                    requirePermission,
                    loadFrameLayers(framesConfig, path, "square", name, false),
                    loadFrameLayers(framesConfig, path, "round", name, true)
            ));
        }
        return result;
    }

    private static List<FrameLayerDefinition> loadFrameLayers(FileConfiguration framesConfig, String framePath,
                                                              String styleKey, String frameName, boolean defaultRound) {
        var directPath = framePath + "." + styleKey;
        var rawLayers = framesConfig.isList(directPath)
                ? framesConfig.getMapList(directPath)
                : framesConfig.getMapList(directPath + ".layers");

        List<FrameLayerDefinition> layers = new ArrayList<>();
        for (var raw : rawLayers) {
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
        var cs = config.getConfigurationSection("worlds.underground-layers.layers");
        if (cs == null)
            return Lists.newArrayList();

        List<UndergroundLayer> list = new ArrayList<>();
        for (var key : cs.getKeys(false)) {
            var path = "worlds.underground-layers.layers." + key;
            List<String> regions = config.getStringList(path + ".wg-regions");
            list.add(new UndergroundLayer(
                    key,
                    regions,
                    config.getInt(path + ".render-from-y", 64),
                    config.getInt(path + ".priority", 0),
                    (float) config.getDouble(path + ".darken", 0.5)
            ));
        }
        return list;
    }

    private static List<PerWorldSettings> loadPerWorldSettings(FileConfiguration config) {
        var cs = config.getConfigurationSection("worlds.overrides");
        if (cs == null)
            return Lists.newArrayList();

        List<PerWorldSettings> list = new ArrayList<>();
        for (var key : cs.getKeys(false)) {
            var path = "worlds.overrides." + key;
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
            if (config.isConfigurationSection(path + ".water")) {
                worldWater = loadWaterRendering(config, path + ".water", waterRendering);
            }

            Boolean cacheEnabled = null;
            if (config.contains(path + ".cache-enabled")) {
                cacheEnabled = config.getBoolean(path + ".cache-enabled", true);
            }

            list.add(new PerWorldSettings(
                    key,
                    config.contains(path + ".max-y") ? config.getInt(path + ".max-y") : null,
                    config.contains(path + ".min-y") ? config.getInt(path + ".min-y") : null,
                    config.contains(path + ".skip-ceiling") ? config.getBoolean(path + ".skip-ceiling") : null,
                    cacheEnabled,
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
                NMinimap.getInstance().getLogger().warning("Invalid water rendering mode '" + modeRaw + "' at " + path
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
        var str = raw.toLowerCase(Locale.ROOT);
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
                                + NumberConversions.square(loc.getZ() - loc2.getZ())) < radiusXZ)
                &&
                (radiusY == 0 || Math.sqrt(NumberConversions.square(loc.getY() - loc2.getY())) < radiusY);

    }
}
