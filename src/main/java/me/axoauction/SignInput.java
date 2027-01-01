package me.axoauction;

import io.papermc.paper.event.packet.UncheckedSignChangeEvent;
import io.papermc.paper.math.Position;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Text input through a client-side sign; no real block is ever placed. */
public final class SignInput implements Listener {
    private record Pending(Location location, Consumer<String> callback) {}

    private final AxoAuction plugin;
    private final Map<UUID, Pending> pending = new HashMap<>();

    SignInput(AxoAuction plugin) { this.plugin = plugin; }

    public void ask(Player p, String prompt, Consumer<String> callback) {
        p.closeInventory();
        Location at = p.getLocation().getBlock().getLocation();
        at.setY(Math.min(at.getBlockY() + 3, p.getWorld().getMaxHeight() - 1));
        pending.put(p.getUniqueId(), new Pending(at, callback));
        p.sendBlockChange(at, Material.OAK_SIGN.createBlockData());
        p.sendSignChange(at, List.of(Component.empty(), Component.text("^^^^^^^^^^^^^^^"), Component.text(prompt), Component.empty()));
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && pending.containsKey(p.getUniqueId())) p.openVirtualSign(Position.block(at), Side.FRONT);
        }, 2);
    }

    @EventHandler public void onSign(UncheckedSignChangeEvent e) {
        Pending request = pending.get(e.getPlayer().getUniqueId());
        if (request == null) return;
        var pos = e.getEditedBlockPosition();
        Location at = request.location();
        if (pos.blockX() != at.getBlockX() || pos.blockY() != at.getBlockY() || pos.blockZ() != at.getBlockZ()) return;
        pending.remove(e.getPlayer().getUniqueId());
        e.setCancelled(true);
        String text = e.lines().isEmpty() ? "" : Text.plain(e.lines().get(0)).trim();
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            p.sendBlockChange(at, at.getBlock().getBlockData());
            request.callback().accept(text.length() > 64 ? text.substring(0, 64) : text);
        });
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { pending.remove(e.getPlayer().getUniqueId()); }
}
