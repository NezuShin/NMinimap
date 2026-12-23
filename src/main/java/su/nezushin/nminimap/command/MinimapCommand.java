package su.nezushin.nminimap.command;

import com.google.common.collect.Lists;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.generator.WorldInfo;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.api.MapScale;
import su.nezushin.nminimap.player.NMapPlayer;
import su.nezushin.nminimap.util.DiskCapacityUtil;
import su.nezushin.nminimap.util.RamCapacityUtil;
import su.nezushin.nminimap.util.config.Config;
import su.nezushin.nminimap.util.config.Message;
import su.nezushin.nminimap.util.config.Permission;

import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;

public class MinimapCommand implements CommandExecutor, TabCompleter {
    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String @NotNull [] args) {


        NMinimap.async(() -> {
            if (args.length >= 2 && args[0].equalsIgnoreCase("admin")) {
                if (!Permission.admin.has(sender)) {
                    Message.insufficient_permissions.send(sender);
                    return;
                }
                if (args[1].equalsIgnoreCase("reload")) {
                    Message.reload_start.send(sender);
                    try {
                        var nminimap = NMinimap.getInstance();

                        nminimap.unload();
                        nminimap.load();
                        Message.reload_complete.send(sender);
                    } catch (Exception ex) {
                        Message.reload_failed.send(sender);
                        NMinimap.getInstance().getLogger().log(Level.SEVERE, "Failed to reload plugin: ", ex);
                    }
                    return;
                } else if (args[1].equalsIgnoreCase("stats")) {
                    var chunkManager = NMinimap.getInstance().getChunkManager();
                    var memoryUsed = RamCapacityUtil.getUsedMemory();
                    var memoryAvailable = RamCapacityUtil.getAvailableMemory();
                    var memoryNminimap = RamCapacityUtil.estimatePluginMemory(chunkManager);
                    Message.admin_stats.replace("{loaded_tiles}", String.valueOf(chunkManager.getLoadedTiles().size()),
                            "{cache_size}", String.valueOf(chunkManager.getChunkCache().getCachedFiles().size()),
                            "{enabled_maps}", String.valueOf(NMinimap.getInstance().getPlayersWithMap().stream().filter(NMapPlayer::isEnabled).count()),
                            "{bedrock_players}", String.valueOf(NMinimap.getInstance().getPlayersWithMap().stream().filter(NMapPlayer::isBedrockPlayer).count()),
                            "{render_queue}", String.valueOf(chunkManager.getAwaitingChunksSize()),
                            "{loading_chunks}", String.valueOf(chunkManager.getLoadingChunks().size()),
                            "{threads}", String.valueOf(Thread.getAllStackTraces().keySet().stream().filter(i -> i.getName().equalsIgnoreCase("NMinimapThread")).count()),
                            "{disk_total_space_g}", RamCapacityUtil.formatGb(DiskCapacityUtil.getTotalSpace()),
                            "{disk_free_space_g}", RamCapacityUtil.formatGb(DiskCapacityUtil.getUsableSpace()),
                            "{disk_total_space}", String.valueOf(DiskCapacityUtil.getTotalSpace()),
                            "{disk_free_space}", String.valueOf(DiskCapacityUtil.getUsableSpace()),
                            "{disk_is_full}", String.valueOf(chunkManager.getChunkCache().isDiskFull()),
                            "{memory_used}", String.valueOf(memoryUsed),
                            "{memory_used_g}", RamCapacityUtil.formatGb(memoryUsed),
                            "{memory_available}", String.valueOf(memoryAvailable),
                            "{memory_available_g}", RamCapacityUtil.formatGb(memoryAvailable),
                            "{memory_nminimap}", String.valueOf(memoryNminimap),
                            "{memory_nminimap_g}", RamCapacityUtil.formatGb(memoryNminimap),
                            "{ram_is_low}", String.valueOf(chunkManager.isRamLow())
                    ).send(sender);
                    return;
                } else if (args[1].equalsIgnoreCase("clean-cache")) {

                    var hasWorld = args.length > 2;


                    if (hasWorld)
                        Message.cache_clean_start_world.replace("{world}", args[2]).send(sender);
                    else
                        Message.cache_clean_start.send(sender);

                    var hasExceptions = hasWorld ?
                            NMinimap.getInstance().getChunkManager().getChunkCache().cleanCache(args[2])
                            :
                            NMinimap.getInstance().getChunkManager().getChunkCache().cleanCache();


                    if (hasExceptions) {
                        Message.cache_clean_failed.send(sender);
                        return;
                    }
                    if (hasWorld)
                        Message.cache_cleaned_world.replace("{world}", args[2]).send(sender);
                    else
                        Message.cache_cleaned.send(sender);
                    return;
                }
            }

            if (!(sender instanceof Player p))
                return;


            var player = NMinimap.getInstance().getPlayersWithMap().stream().filter(i -> i.getPlayer().equals(p)).findFirst().orElse(null);

            if (player == null)//!?
                return;

            if (Config.commandPermissionUse && !Permission.command_minimap.has(p)) {
                Message.insufficient_permissions.send(p);
                return;
            }

            if (player.isBedrockPlayer() && !Permission.bedrock_bypass.has(p)) {
                Message.bedrock_is_not_allowed.send(p);
                return;
            }

            if (args.length == 1) {
                if (args[0].equalsIgnoreCase("enable")) {
                    player.setEnabled(true);
                    Message.map_enabled.send(p);
                    return;
                } else if (args[0].equalsIgnoreCase("disable")) {
                    player.setEnabled(false);
                    Message.map_disabled.send(p);
                    return;
                }
            } else if (args.length == 2) {
                if (args[0].equalsIgnoreCase("scale")) {

                    var scale = MapScale.parse(args[1]);
                    if (scale == null || scale.factor() > Config.maxScale) {
                        Message.incorrect_scale.send(p);
                        return;
                    }

                    if (Config.scaleUsePermission && !p.hasPermission(scale.permission())) {
                        Message.you_cannot_use_this_scale.send(p);
                        return;
                    }

                    player.setScale(scale);
                    Message.scale_set.replace("{scale}", scale.label()).send(p);
                    return;
                } else if (args[0].equalsIgnoreCase("style")) {
                    player.setRound(args[1].equalsIgnoreCase("round"));
                    Message.style_set.replace("{style}", player.isRound() ? Message.style_round.asString() : Message.style_square.asString()).send(p);
                    return;
                } else if (args[0].equalsIgnoreCase("side")) {
                    player.setRight(args[1].equalsIgnoreCase("right"));
                    Message.side_set.replace("{side}", player.isRight() ? Message.side_right.asString() : Message.side_left.asString()).send(p);
                    return;
                } else if (args[0].equalsIgnoreCase("radar")) {
                    if (args[1].equalsIgnoreCase("enable")) {
                        if (!Config.allowMobRadar) {
                            Message.radar_disabled_on_server.send(p);
                            return;
                        }
                        if (Config.mobRadarUsePermission && !Permission.allow_radar.has(p)) {
                            Message.you_cannot_use_radar.send(p);
                            return;
                        }
                        player.setRadarEnabled(true);
                        Message.radar_enabled.send(p);
                        return;
                    } else if (args[1].equalsIgnoreCase("disable")) {
                        player.setRadarEnabled(false);
                        Message.radar_disabled.send(p);
                        return;
                    }
                } else if (args[0].equalsIgnoreCase("frame")) {
                    if (args[1].equalsIgnoreCase("none")) {
                        player.setFrame(null);
                        Message.frame_removed.send(p);
                        return;
                    }

                    var matched = NMinimap.getInstance().getFrameManager().getFrame(args[1]);
                    if (matched == null || (matched.usePermission() && !p.hasPermission("nminimap.frame." + matched.name()))) {
                        Message.incorrect_frame.send(p);
                        return;
                    }

                    player.setFrame(matched.name());
                    Message.frame_set.replace("{frame}", matched.name()).send(p);
                    return;
                } else if (args[0].equalsIgnoreCase("uiscale")) {
                    if (args[1].equalsIgnoreCase("auto")) {
                        player.setUiScale(0);
                        Message.uiscale_set.replace("{scale}", "auto").send(p);
                        return;
                    }

                    int uiScale;
                    try {
                        uiScale = Integer.parseInt(args[1]);
                    } catch (NumberFormatException ex) {
                        Message.incorrect_uiscale.replace("{scales}", Config.formatAllowedUiScales()).send(p);
                        return;
                    }

                    if (uiScale < 1 || !Config.isUiScaleAllowed(uiScale)) {
                        Message.incorrect_uiscale.replace("{scales}", Config.formatAllowedUiScales()).send(p);
                        return;
                    }

                    player.setUiScale(uiScale);
                    Message.uiscale_set.replace("{scale}", String.valueOf(uiScale)).send(p);
                    return;
                }
            }
            Message.help.send(p);
        });


        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command
            command, @NotNull String label, @NotNull String @NotNull [] args) {
        if (Config.commandPermissionUse && !Permission.command_minimap.has(sender) && !Permission.admin.has(sender))
            return List.of();

        if (args.length == 1) {
            return Lists.newArrayList("scale", "uiscale", "style", "side", "radar", "frame", "enable", "disable", "admin")
                    .stream().filter(i -> StringUtil.startsWithIgnoreCase(i, args[0])).toList();
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("scale"))
                return Arrays.stream(MapScale.values())
                        .filter(s -> s != MapScale.CLOSEST || Config.scaleTabCompleteHalf)
                        .filter(s -> s.factor() <= Config.maxScale)
                        .filter(s -> !Config.scaleUsePermission || sender.hasPermission(s.permission()))
                        .map(MapScale::label)
                        .filter(i -> StringUtil.startsWithIgnoreCase(i, args[1]))
                        .toList();
            else if (args[0].equalsIgnoreCase("uiscale")) {
                var suggestions = Lists.<String>newArrayList("auto");
                for (var value : Config.mapDisplayScaleAllowed)
                    suggestions.add(String.valueOf(value));
                return suggestions.stream()
                        .filter(i -> StringUtil.startsWithIgnoreCase(i, args[1]))
                        .toList();
            }
            else if (args[0].equalsIgnoreCase("style"))
                return Lists.newArrayList("square", "round")
                        .stream().filter(i -> StringUtil.startsWithIgnoreCase(i, args[1])).toList();
            else if (args[0].equalsIgnoreCase("side"))
                return Lists.newArrayList("left", "right")
                        .stream().filter(i -> StringUtil.startsWithIgnoreCase(i, args[1])).toList();
            else if (args[0].equalsIgnoreCase("radar"))
                return Lists.newArrayList("enable", "disable")
                        .stream().filter(i -> StringUtil.startsWithIgnoreCase(i, args[1])).toList();
            else if (args[0].equalsIgnoreCase("frame")) {
                var manager = NMinimap.getInstance().getFrameManager();
                var suggestions = Lists.newArrayList(manager.getFrameNames());
                suggestions.add("none");
                return suggestions.stream()
                        .filter(i -> StringUtil.startsWithIgnoreCase(i, args[1]))
                        .filter(frame -> {
                            var baked = manager.getFrame(frame);
                            return baked == null || !baked.usePermission() || sender.hasPermission("nminimap.frame." + baked.name());
                        })
                        .toList();
            }
            else if (args[0].equalsIgnoreCase("admin"))
                return Lists.newArrayList("reload", "stats", "clean-cache")
                        .stream().filter(i -> StringUtil.startsWithIgnoreCase(i, args[1])).toList();
        } else if (args.length == 3) {
            if (args[1].equalsIgnoreCase("clean-cache"))
                return Bukkit.getWorlds().stream().map(WorldInfo::getName).filter(i -> StringUtil.startsWithIgnoreCase(i, args[2])).toList();
        }
        return List.of();
    }
}
