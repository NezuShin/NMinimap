package su.nezushin.nminimap.listeners;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import su.nezushin.nminimap.NMinimap;
import su.nezushin.nminimap.util.SchedulerUtil;

public class PlayerListener implements Listener {


    @EventHandler
    public void join(PlayerJoinEvent e) {
        var p = e.getPlayer();

        NMinimap.getInstance().loadPlayer(p);

        if (p.hasPermission("nminimap.admin"))
            NMinimap.getInstance().getUpdateCheckerManager().notifyIfHasNewVersion(p);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        var player = e.getPlayer();

        NMinimap.async(() -> {
            NMinimap.getInstance().getPlayersWithMap().removeIf(i -> {
                if (i.getPlayer().equals(player)) {
                    i.onQuit();
                    return true;
                }
                return false;
            });
        });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        // Cross-world teleports and respawns are handled via PacketType.Play.Server.RESPAWN in PacketManager
        if (e.getTo() != null && !e.getFrom().getWorld().equals(e.getTo().getWorld()))
            return;

        var p = e.getPlayer();

        SchedulerUtil.getScheduler().async(() -> {
            if (!p.isOnline())
                return;
            NMinimap.getInstance().getPlayersWithMap().stream()
                    .filter(i -> i.getPlayer().equals(p))
                    .findFirst()
                    .ifPresent(i -> i.respawnEntities(true));
        }, 2);
    }

}
