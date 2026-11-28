package pl.vouchery;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public class VoucherPlugin extends JavaPlugin implements Listener {

    private VoucherManager manager;
    private AdminGui gui;

    @Override
    public void onEnable() {
        if (getServer().getPluginManager().getPlugin("LuckPerms") == null) {
            getLogger().severe("Brak LuckPerms! Wylaczam plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        manager = new VoucherManager(this);
        gui = new AdminGui(this, manager);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(gui, this);
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        if (manager.getId(item) == null) return;
        e.setCancelled(true);
        if (!p.hasPermission("vouchery.use")) {
            p.sendMessage(manager.msg("no-use-permission"));
            return;
        }
        manager.redeem(p, item);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!s.hasPermission("vouchery.admin")) {
            s.sendMessage(manager.msg("no-permission"));
            return true;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("panel")) {
            if (s instanceof Player p) gui.openMain(p);
            else s.sendMessage(manager.msg("only-player"));
            return true;
        }
        switch (a[0].toLowerCase()) {
            case "reload" -> {
                reloadConfig();
                s.sendMessage(manager.msg("reload"));
            }
            case "list" -> s.sendMessage(manager.msg("list", "%list%", String.join(", ", manager.ids())));
            case "give" -> {
                if (a.length < 3) {
                    s.sendMessage(manager.msg("usage"));
                    return true;
                }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) {
                    s.sendMessage(manager.msg("player-offline"));
                    return true;
                }
                String id = a[2].toLowerCase();
                if (!manager.exists(id)) {
                    s.sendMessage(manager.msg("unknown-voucher", "%id%", id));
                    return true;
                }
                int amount = Math.max(1, Math.min(64, a.length > 3 ? VoucherManager.parseInt(a[3], 1) : 1));
                int days = Math.max(0, a.length > 4 ? VoucherManager.parseInt(a[4], manager.days(id)) : manager.days(id));
                manager.give(t, id, amount, days);
                s.sendMessage(manager.msg("gave", "%player%", t.getName(), "%id%", id, "%amount%", String.valueOf(amount)));
            }
            default -> s.sendMessage(manager.msg("usage"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] a) {
        if (!s.hasPermission("vouchery.admin")) return List.of();
        if (a.length == 1) return filter(List.of("panel", "give", "list", "reload"), a[0]);
        if (a.length == 2 && a[0].equalsIgnoreCase("give")) return null;
        if (a.length == 3 && a[0].equalsIgnoreCase("give")) return filter(new ArrayList<>(manager.ids()), a[2]);
        return List.of();
    }

    private List<String> filter(List<String> in, String prefix) {
        return in.stream().filter(x -> x.toLowerCase().startsWith(prefix.toLowerCase())).toList();
    }
}
