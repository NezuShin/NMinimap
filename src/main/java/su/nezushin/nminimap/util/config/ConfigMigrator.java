package su.nezushin.nminimap.util.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Migrates legacy v1 {@code config.yml} files to the v2 split layout
 * ({@code config.yml}, {@code markers.yml}, {@code frames.yml}).
 */
public final class ConfigMigrator {

    public static final int CURRENT_CONFIG_VERSION = 2;

    public record MigrationResult(
            YamlConfiguration config,
            YamlConfiguration markers,
            YamlConfiguration frames
    ) {
    }

    private ConfigMigrator() {
    }

    public static boolean isLegacyV1(FileConfiguration config) {
        if (config.getInt("config-version", 0) >= CURRENT_CONFIG_VERSION)
            return false;

        boolean hasV2Keys = config.isConfigurationSection("general")
                || config.isConfigurationSection("player-defaults")
                || config.isConfigurationSection("display")
                || config.isConfigurationSection("rendering")
                || config.isConfigurationSection("worlds")
                || config.isConfigurationSection("performance");

        boolean hasV1Keys = config.contains("map-id")
                || config.contains("rgb-mode")
                || config.contains("map-pixel-size")
                || config.contains("map-display")
                || config.contains("default-settings")
                || config.contains("water-rendering")
                || config.contains("multi-layer-render")
                || config.contains("per-world-settings")
                || config.contains("disallowed-worlds")
                || config.contains("markers")
                || config.contains("frames")
                || config.contains("static-markers")
                || config.contains("underground-layers")
                || config.contains("cache")
                || config.contains("max-render-threads")
                || config.contains("language")
                || config.contains("scale")
                || config.contains("command-permission");

        return hasV1Keys && !hasV2Keys;
    }

    public static File backupLegacyConfig(File configFile) throws IOException {
        var parent = configFile.getParentFile();
        var backup = new File(parent, "config.yml.v1.bak");
        int suffix = 1;
        while (backup.exists()) {
            backup = new File(parent, "config.yml.v1.bak." + suffix++);
        }
        Files.copy(configFile.toPath(), backup.toPath(), StandardCopyOption.COPY_ATTRIBUTES);
        return backup;
    }

    public static MigrationResult migrateV1(FileConfiguration legacy) {
        var config = new YamlConfiguration();
        var markers = new YamlConfiguration();
        var frames = new YamlConfiguration();

        config.set("config-version", CURRENT_CONFIG_VERSION);

        migrateGeneral(legacy, config);
        migratePlayerDefaultsAndDisplay(legacy, config);
        migrateRendering(legacy, config);
        migrateWorlds(legacy, config);
        migrateResourcepack(legacy, config);
        migrateModsCompatibility(legacy, config);
        migratePerformance(legacy, config);
        migrateDatabase(legacy, config);

        migrateMarkers(legacy, markers);
        migrateFrames(legacy, frames);

        return new MigrationResult(config, markers, frames);
    }

    private static void migrateGeneral(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "language", out, "general.language");
        copyIfSet(legacy, "updates.check-for-updates", out, "general.check-for-updates");
        copyIfSet(legacy, "config.allow-config-updates", out, "general.allow-config-updates");
        copyIfSet(legacy, "command-permission.use", out, "general.commands.require-permission");
        copyIfSet(legacy, "command-permission.apply-to-minimap", out, "general.commands.disable-minimap-without-permission");
    }

    private static void migratePlayerDefaultsAndDisplay(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "default-settings.enable-anyway", out, "player-defaults.auto-enable.always");
        copyIfSet(legacy, "default-settings.enable-if-brand-is", out, "player-defaults.auto-enable.brands");
        copyIfSet(legacy, "default-settings.side", out, "player-defaults.side");
        copyIfSet(legacy, "default-settings.style", out, "player-defaults.style");
        copyIfSet(legacy, "default-settings.frame", out, "player-defaults.frame");
        copyIfSet(legacy, "default-settings.scale", out, "player-defaults.scale");
        copyIfSet(legacy, "default-settings.enable-mob-radar", out, "player-defaults.mob-radar");

        copyIfSet(legacy, "map-pixel-size", out, "display.pixel-size");
        copyIfSet(legacy, "map-display.offset.x", out, "display.offset.x");
        copyIfSet(legacy, "map-display.offset.y", out, "display.offset.y");

        copyIfSet(legacy, "scale.max-scale", out, "display.scale.max");
        copyIfSet(legacy, "scale.tab-complete-half-scale", out, "display.scale.tab-complete-half");
        copyIfSet(legacy, "scale.use-permission", out, "display.scale.require-permission");

        if (legacy.isConfigurationSection("map-display.scale")) {
            copyIfSet(legacy, "map-display.scale.default", out, "player-defaults.ui-scale");
            copyIfSet(legacy, "map-display.scale.allowed", out, "display.ui-scale.allowed");
        } else if (legacy.contains("map-display.scale")) {
            var raw = legacy.getString("map-display.scale");
            if (raw != null && !raw.isBlank()) {
                var trimmed = raw.trim();
                try {
                    out.set("player-defaults.ui-scale", Integer.parseInt(trimmed));
                } catch (NumberFormatException ex) {
                    out.set("player-defaults.ui-scale", trimmed);
                }
            }
        }
    }

    private static void migrateRendering(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "map-id", out, "rendering.map-id");
        copyIfSet(legacy, "rgb-mode", out, "rendering.rgb-mode");
        copyIfSet(legacy, "skip-ceiling", out, "rendering.skip-ceiling");
        copyIfSet(legacy, "biome-blend-radius", out, "rendering.biome-blend-radius");

        copyWaterSection(legacy.getConfigurationSection("water-rendering"), out, "rendering.water");

        copyIfSet(legacy, "multi-layer-render.max-layers", out, "rendering.multi-layer.max-layers");
        copyIfSet(legacy, "multi-layer-render.min-air-gap", out, "rendering.multi-layer.min-air-gap");

        if (legacy.contains("multi-layer-render.darken-min")) {
            out.set("rendering.multi-layer.darken.min", legacy.get("multi-layer-render.darken-min"));
        } else if (legacy.contains("multi-layer-render.darken")) {
            out.set("rendering.multi-layer.darken.min", legacy.get("multi-layer-render.darken"));
        }

        if (legacy.contains("multi-layer-render.darken-max")) {
            out.set("rendering.multi-layer.darken.max", legacy.get("multi-layer-render.darken-max"));
        } else if (legacy.contains("multi-layer-render.darken")) {
            out.set("rendering.multi-layer.darken.max", legacy.get("multi-layer-render.darken"));
        }

        copyIfSet(legacy, "multi-layer-render.darken-distance", out, "rendering.multi-layer.darken.distance");
        copyIfSet(legacy, "multi-layer-render.connected-caves.enable", out, "rendering.multi-layer.connected-caves.enabled");
        copyIfSet(legacy, "multi-layer-render.connected-caves.min-overlap", out, "rendering.multi-layer.connected-caves.min-overlap");
        copyIfSet(legacy, "multi-layer-render.connected-caves.max-y-difference", out, "rendering.multi-layer.connected-caves.max-y-difference");
        copyIfSet(legacy, "multi-layer-render.connected-caves.max-distance", out, "rendering.multi-layer.connected-caves.max-distance");
        copyIfSet(legacy, "multi-layer-render.layer-skip-blocks", out, "rendering.multi-layer.skip-blocks");
    }

    private static void migrateWorlds(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "disallowed-worlds.blacklist", out, "worlds.disabled.names");
        copyIfSet(legacy, "disallowed-worlds.regex", out, "worlds.disabled.regex");

        if (legacy.isConfigurationSection("per-world-settings")) {
            var oldSection = legacy.getConfigurationSection("per-world-settings");
            var newSection = out.createSection("worlds.overrides");
            for (var key : oldSection.getKeys(false)) {
                var src = oldSection.getConfigurationSection(key);
                if (src == null)
                    continue;
                var dstPath = "worlds.overrides." + key;
                out.createSection(dstPath);
                copyIfSet(src, "worlds", out, dstPath + ".worlds");
                copyIfSet(src, "regex", out, dstPath + ".regex");
                copyIfSet(src, "min-y", out, dstPath + ".min-y");
                copyIfSet(src, "max-y", out, dstPath + ".max-y");
                copyIfSet(src, "skip-ceiling", out, dstPath + ".skip-ceiling");
                copyIfSet(src, "ceiling-blocks", out, dstPath + ".ceiling-blocks");
                copyIfSet(src, "allow-file-cache", out, dstPath + ".cache-enabled");
                copyWaterSection(src.getConfigurationSection("water-rendering"), out, dstPath + ".water");
            }
        }

        copyIfSet(legacy, "worldguard-region-update-interval", out, "worlds.underground-layers.update-interval");

        if (legacy.isConfigurationSection("underground-layers")) {
            var oldSection = legacy.getConfigurationSection("underground-layers");
            out.createSection("worlds.underground-layers.layers");
            for (var key : oldSection.getKeys(false)) {
                var src = oldSection.getConfigurationSection(key);
                if (src == null)
                    continue;
                var dstPath = "worlds.underground-layers.layers." + key;
                out.createSection(dstPath);
                copyIfSet(src, "wg-regions", out, dstPath + ".wg-regions");
                copyIfSet(src, "render-from-y", out, dstPath + ".render-from-y");
                copyIfSet(src, "priority", out, dstPath + ".priority");
                copyIfSet(src, "darken", out, dstPath + ".darken");
            }
        }
    }

    private static void migrateResourcepack(FileConfiguration legacy, YamlConfiguration out) {
        Boolean legacyCopyAll = null;
        if (legacy.contains("resourcepack.copy-defaults") && !legacy.isConfigurationSection("resourcepack.copy-defaults")) {
            legacyCopyAll = legacy.getBoolean("resourcepack.copy-defaults", true);
        }

        if (legacy.contains("resourcepack.copy-markers")) {
            out.set("resourcepack.copy-defaults.markers", legacy.getBoolean("resourcepack.copy-markers"));
        } else if (legacyCopyAll != null) {
            out.set("resourcepack.copy-defaults.markers", legacyCopyAll);
        }

        if (legacy.contains("resourcepack.copy-frames")) {
            out.set("resourcepack.copy-defaults.frames", legacy.getBoolean("resourcepack.copy-frames"));
        } else if (legacyCopyAll != null) {
            out.set("resourcepack.copy-defaults.frames", legacyCopyAll);
        }

        if (legacy.contains("resourcepack.copy-shaders")) {
            out.set("resourcepack.copy-defaults.shaders", legacy.getBoolean("resourcepack.copy-shaders"));
        } else if (legacyCopyAll != null) {
            out.set("resourcepack.copy-defaults.shaders", legacyCopyAll);
        }

        copyIfSet(legacy, "resourcepack.enable-stitch", out, "resourcepack.enable-stitch");
        copyIfSet(legacy, "resourcepack.copy-destinations", out, "resourcepack.output.copy-to");
        copyIfSet(legacy, "resourcepack.zip-destinations", out, "resourcepack.output.zip-to");

        copyIfSet(legacy, "resourcepack.pack-mcmeta.enable", out, "resourcepack.pack-mcmeta.enabled");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.description", out, "resourcepack.pack-mcmeta.description");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.use-formats", out, "resourcepack.pack-mcmeta.include-legacy-formats");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.overlays.enable-1-21-11", out, "resourcepack.pack-mcmeta.overlays.v1-21-11");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.overlays.enable-26-1", out, "resourcepack.pack-mcmeta.overlays.v26-1");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.overlays.enable-26-2", out, "resourcepack.pack-mcmeta.overlays.v26-2");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.overlays.enable-26-3", out, "resourcepack.pack-mcmeta.overlays.v26-3");
        copyIfSet(legacy, "resourcepack.pack-mcmeta.overlays.enable-26-4", out, "resourcepack.pack-mcmeta.overlays.v26-4");
    }

    private static void migrateModsCompatibility(FileConfiguration legacy, YamlConfiguration out) {
        if (legacy.contains("mods-compatibility.mode")) {
            var rawMode = legacy.get("mods-compatibility.mode");
            out.set("mods-compatibility.mode", convertLegacyModMode(rawMode));
        }
        copyIfSet(legacy, "mods-compatibility.allow-radar", out, "mods-compatibility.allow-radar");
        copyIfSet(legacy, "mods-compatibility.enable-voxel-map", out, "mods-compatibility.mods.voxel-map");
        copyIfSet(legacy, "mods-compatibility.enable-xaeros-map", out, "mods-compatibility.mods.xaeros-minimap");
        copyIfSet(legacy, "mods-compatibility.enable-journey-map", out, "mods-compatibility.mods.journey-map");
    }

    private static String convertLegacyModMode(Object rawMode) {
        if (rawMode instanceof Number n) {
            return switch (n.intValue()) {
                case 1 -> "always-disable";
                case 2 -> "disable-when-active";
                default -> "allow";
            };
        }
        if (rawMode != null) {
            var str = rawMode.toString().trim().toLowerCase(Locale.ROOT);
            return switch (str) {
                case "1", "always-disable", "always" -> "always-disable";
                case "2", "disable-when-active", "when-active" -> "disable-when-active";
                default -> "allow";
            };
        }
        return "disable-when-active";
    }

    private static void migratePerformance(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "max-render-threads", out, "performance.max-render-threads");
        copyIfSet(legacy, "player-render-interval", out, "performance.player-render-interval");
        copyIfSet(legacy, "cache.available-ram-threshold", out, "performance.min-free-ram");
        copyIfSet(legacy, "cache.available-disk-space-threshold", out, "performance.min-free-disk");

        copyIfSet(legacy, "cache.allow-file-cache", out, "performance.cache.enabled");
        copyIfSet(legacy, "cache.render-new-chunks", out, "performance.cache.render-new-chunks");
        copyIfSet(legacy, "cache.load-delay", out, "performance.cache.load-delay");
        copyIfSet(legacy, "cache.validate-worlds", out, "performance.cache.validate-worlds");
        copyIfSet(legacy, "cache.delete-if-read-failed", out, "performance.cache.delete-corrupted");
        copyIfSet(legacy, "cache.re-render-when-config-changed", out, "performance.cache.re-render-on-config-change");
    }

    private static void migrateDatabase(FileConfiguration legacy, YamlConfiguration out) {
        if (legacy.contains("database.mysql.use")) {
            out.set("database.type", legacy.getBoolean("database.mysql.use", false) ? "mysql" : "sqlite");
        }
        copyIfSet(legacy, "database.mysql.host", out, "database.mysql.host");
        copyIfSet(legacy, "database.mysql.port", out, "database.mysql.port");
        copyIfSet(legacy, "database.mysql.database", out, "database.mysql.database");
        copyIfSet(legacy, "database.mysql.username", out, "database.mysql.username");
        copyIfSet(legacy, "database.mysql.password", out, "database.mysql.password");
        copyIfSet(legacy, "database.mysql.ssl", out, "database.mysql.ssl");
        copyIfSet(legacy, "database.mysql.table-names.players", out, "database.mysql.tables.players");
    }

    private static void migrateMarkers(FileConfiguration legacy, YamlConfiguration out) {
        copyIfSet(legacy, "markers.player-marker", out, "player.icon");

        copyIfSet(legacy, "markers.another-players-marker", out, "other-players.icon");
        copyIfSet(legacy, "markers.another-players-settings.hide-in-game-modes", out, "other-players.hide-in-game-modes");
        copyIfSet(legacy, "markers.another-players-settings.hide-with-invisibility", out, "other-players.hide-when-invisible");
        copyIfSet(legacy, "markers.another-players-settings.hide-permission", out, "other-players.hide-with-permission");
        copyIfSet(legacy, "markers.another-players-settings.hide-outside-radius.xz", out, "other-players.max-distance.xz");
        copyIfSet(legacy, "markers.another-players-settings.hide-outside-radius.y", out, "other-players.max-distance.y");

        copyIfSet(legacy, "markers.mob-radar.enable", out, "mob-radar.enabled");
        copyIfSet(legacy, "markers.mob-radar.use-permission", out, "mob-radar.require-permission");
        copyIfSet(legacy, "markers.mob-radar.update-interval", out, "mob-radar.update-interval");
        copyIfSet(legacy, "markers.mob-radar.hide-outside-radius.xz", out, "mob-radar.max-distance.xz");
        copyIfSet(legacy, "markers.mob-radar.hide-outside-radius.y", out, "mob-radar.max-distance.y");
        copyIfSet(legacy, "markers.mob-radar.allowed-mobs", out, "mob-radar.allowed-mobs");
        copyIfSet(legacy, "markers.mob-radar.disallowed-mobs", out, "mob-radar.disallowed-mobs");

        boolean defaultAllowRotation = true;
        if (legacy.isConfigurationSection("markers.mob-radar.default-marker")) {
            copyIfSet(legacy, "markers.mob-radar.default-marker.icon", out, "mob-radar.default-marker.icon");
            copyIfSet(legacy, "markers.mob-radar.default-marker.allow-rotation", out, "mob-radar.default-marker.allow-rotation");
            defaultAllowRotation = legacy.getBoolean("markers.mob-radar.default-marker.allow-rotation", true);
        } else if (legacy.contains("markers.mob-radar.default-marker")) {
            out.set("mob-radar.default-marker.icon", legacy.getString("markers.mob-radar.default-marker"));
            out.set("mob-radar.default-marker.allow-rotation", true);
        }

        if (legacy.isConfigurationSection("markers.mob-radar.mob-markers")) {
            var oldMobMarkers = legacy.getConfigurationSection("markers.mob-radar.mob-markers");
            out.createSection("mob-radar.mob-markers");
            for (var mob : oldMobMarkers.getKeys(false)) {
                var dstPath = "mob-radar.mob-markers." + mob;
                if (oldMobMarkers.isConfigurationSection(mob)) {
                    var src = oldMobMarkers.getConfigurationSection(mob);
                    out.createSection(dstPath);
                    copyIfSet(src, "icon", out, dstPath + ".icon");
                    copyIfSet(src, "allow-rotation", out, dstPath + ".allow-rotation");
                } else {
                    out.set(dstPath + ".icon", oldMobMarkers.getString(mob));
                    out.set(dstPath + ".allow-rotation", defaultAllowRotation);
                }
            }
        }

        if (legacy.isConfigurationSection("static-markers")) {
            var oldStatic = legacy.getConfigurationSection("static-markers");
            out.createSection("static");
            for (var key : oldStatic.getKeys(false)) {
                var src = oldStatic.getConfigurationSection(key);
                if (src == null)
                    continue;
                var dstPath = "static." + key;
                out.createSection(dstPath);
                copyIfSet(src, "icon", out, dstPath + ".icon");
                copyIfSet(src, "world", out, dstPath + ".world");
                copyIfSet(src, "x", out, dstPath + ".x");
                copyIfSet(src, "y", out, dstPath + ".y");
                copyIfSet(src, "z", out, dstPath + ".z");
                copyIfSet(src, "yaw", out, dstPath + ".yaw");
                copyIfSet(src, "pitch", out, dstPath + ".pitch");
            }
        }

        if (legacy.isConfigurationSection("markers.sizes")) {
            var oldSizes = legacy.getConfigurationSection("markers.sizes");
            out.createSection("icons");
            for (var key : oldSizes.getKeys(false)) {
                var src = oldSizes.getConfigurationSection(key);
                if (src == null)
                    continue;
                var dstPath = "icons." + key;
                out.createSection(dstPath);
                copyIfSet(src, "width", out, dstPath + ".width");
                copyIfSet(src, "height", out, dstPath + ".height");
                copyIfSet(src, "keep-upright", out, dstPath + ".keep-upright");
            }
        }
    }

    private static void migrateFrames(FileConfiguration legacy, YamlConfiguration out) {
        if (!legacy.isConfigurationSection("frames"))
            return;

        var oldFrames = legacy.getConfigurationSection("frames");
        out.createSection("frames");
        for (var name : oldFrames.getKeys(false)) {
            var src = oldFrames.getConfigurationSection(name);
            if (src == null)
                continue;
            var dstPath = "frames." + name;
            out.createSection(dstPath);
            if (src.contains("use-permission")) {
                out.set(dstPath + ".require-permission", src.getBoolean("use-permission", false));
            } else if (src.contains("require-permission")) {
                out.set(dstPath + ".require-permission", src.getBoolean("require-permission", false));
            } else {
                out.set(dstPath + ".require-permission", false);
            }

            copyFrameLayers(src, "square", out, dstPath + ".square");
            copyFrameLayers(src, "round", out, dstPath + ".round");
        }
    }

    private static void copyFrameLayers(ConfigurationSection frameSection, String styleKey, YamlConfiguration out, String dstPath) {
        List<Map<?, ?>> rawLayers = null;
        if (frameSection.isList(styleKey + ".layers")) {
            rawLayers = frameSection.getMapList(styleKey + ".layers");
        } else if (frameSection.isList(styleKey)) {
            rawLayers = frameSection.getMapList(styleKey);
        }

        if (rawLayers == null)
            return;

        List<Map<String, Object>> copied = new ArrayList<>(rawLayers.size());
        for (var layer : rawLayers) {
            copied.add(deepCopyMap(layer));
        }
        out.set(dstPath, copied);
    }

    private static Map<String, Object> deepCopyMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (var entry : source.entrySet()) {
            var key = String.valueOf(entry.getKey());
            var value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                result.put(key, deepCopyMap(nested));
            } else if (value instanceof List<?> list) {
                result.put(key, new ArrayList<>(list));
            } else {
                result.put(key, value);
            }
        }
        return result;
    }

    private static void copyWaterSection(ConfigurationSection src, YamlConfiguration out, String dstPath) {
        if (src == null)
            return;
        out.createSection(dstPath);
        copyIfSet(src, "mode", out, dstPath + ".mode");
        copyIfSet(src, "min-opacity", out, dstPath + ".min-opacity");
        copyIfSet(src, "max-opacity", out, dstPath + ".max-opacity");
        copyIfSet(src, "depth-for-max-opacity", out, dstPath + ".depth-for-max-opacity");
        copyIfSet(src, "max-sampled-depth", out, dstPath + ".max-sampled-depth");
        copyIfSet(src, "underwater-darken", out, dstPath + ".underwater-darken");
        copyIfSet(src, "checkerboard", out, dstPath + ".checkerboard");
    }

    private static void copyIfSet(ConfigurationSection src, String srcPath, YamlConfiguration dst, String dstPath) {
        if (src.contains(srcPath)) {
            dst.set(dstPath, src.get(srcPath));
        }
    }
}
