package pl.vouchery;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.luckperms.api.LuckPermsProvider;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class AdminGui implements Listener {

    private static class Holder implements InventoryHolder {
        final String type;
        final String id;
        Inventory inv;

        Holder(String type, String id) {
            this.type = type;
            this.id = id;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final VoucherPlugin plugin;
    private final VoucherManager manager;
    private final Map<UUID, Consumer<String>> pending = new ConcurrentHashMap<>();

    public AdminGui(VoucherPlugin plugin, VoucherManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    private static Component c(String s) {
        return VoucherManager.c(s);
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        meta.lore(Arrays.stream(lore).map(VoucherManager::c).toList());
        it.setItemMeta(meta);
        return it;
    }

    private void set(String id, String key, Object value) {
        plugin.getConfig().set("vouchers." + id + "." + key, value);
        plugin.saveConfig();
    }

    private void ask(Player p, String prompt, Consumer<String> cb) {
        p.closeInventory();
        pending.put(p.getUniqueId(), cb);
        p.sendMessage(manager.msg("input-prompt", "%prompt%", prompt));
    }

    public void openMain(Player p) {
        Holder h = new Holder("main", null);
        h.inv = Bukkit.createInventory(h, 54, c("&8Vouchery – panel admina"));
        fillMain(h.inv);
        p.openInventory(h.inv);
    }

    private void fillMain(Inventory inv) {
        inv.clear();
        int i = 0;
        for (String id : manager.ids()) {
            if (i >= 45) break;
            ItemStack it = manager.create(id, manager.days(id), 1);
            ItemMeta m = it.getItemMeta();
            List<Component> lore = new ArrayList<>();
            if (m.lore() != null) lore.addAll(m.lore());
            lore.add(Component.empty());
            lore.add(c("&8ID: &7" + id));
            lore.add(c("&eLPM &7- edytuj"));
            lore.add(c("&ePPM &7- odbierz 1 sztukę"));
            m.lore(lore);
            it.setItemMeta(m);
            inv.setItem(i++, it);
        }
        inv.setItem(49, named(Material.EMERALD, "&aNowy voucher", "&7Kliknij i wpisz ID na czacie"));
        inv.setItem(53, named(Material.REDSTONE, "&ePrzeładuj config"));
    }

    public void openEditor(Player p, String id) {
        Holder h = new Holder("edit", id);
        h.inv = Bukkit.createInventory(h, 36, c("&8Edycja: " + id));
        fillEditor(h.inv, id);
        p.openInventory(h.inv);
    }

    private void fillEditor(Inventory inv, String id) {
        ItemStack glass = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, glass);

        var s = plugin.getConfig().getConfigurationSection("vouchers." + id);
        int days = manager.days(id);
        String model = s.getString("item-model", "");
        boolean glow = s.getBoolean("glow", true);
        boolean bc = s.getBoolean("broadcast", true);

        inv.setItem(4, manager.create(id, days, 1));
        inv.setItem(10, named(Material.CLOCK, "&eCzas: &f" + manager.durationText(days),
                "&7LPM &8+1 dzień", "&7PPM &8-1 dzień", "&7Shift+LPM &8+7 dni", "&7Shift+PPM &8-7 dni", "&70 = na stałe"));
        inv.setItem(11, named(Material.PAPER, "&eWpisz dni na czacie", "&7Kliknij, aby wpisać liczbę dni"));
        inv.setItem(12, named(Material.NAME_TAG, "&eGrupa LuckPerms: &f" + s.getString("group", id), "&7Kliknij, aby zmienić"));
        inv.setItem(13, named(Material.OAK_SIGN, "&eNazwa rangi: &r" + s.getString("name", id), "&7Kliknij, aby zmienić (kody &)"));
        inv.setItem(14, named(Material.PAINTING, "&eItem model: &f" + (model.isBlank() ? "brak" : model),
                "&7Np. vouchery:vip", "&7Wpisz &f- &7aby wyczyścić"));
        inv.setItem(15, named(Material.COMPARATOR, "&eCustomModelData: &f" + s.getInt("custom-model-data", 0),
                "&7Kliknij, aby zmienić (0 = wyłączone)"));
        inv.setItem(16, named(glow ? Material.GLOWSTONE_DUST : Material.GUNPOWDER,
                "&eŚwiecenie: " + (glow ? "&aWŁ" : "&cWYŁ"), "&7Kliknij, aby przełączyć"));
        inv.setItem(19, named(bc ? Material.LIME_DYE : Material.GRAY_DYE,
                "&eOgłoszenie na czacie: " + (bc ? "&aWŁ" : "&cWYŁ"), "&7Kliknij, aby przełączyć"));
        inv.setItem(21, named(Material.CHEST, "&aDaj sobie", "&7LPM &8x1", "&7Shift+LPM &8x16"));
        inv.setItem(22, named(Material.PLAYER_HEAD, "&aDaj graczowi", "&7Wpisz na czacie: &fnick [ilość] [dni]"));
        inv.setItem(25, named(Material.TNT, "&cUsuń voucher", "&7Shift+LPM, aby potwierdzić"));
        inv.setItem(31, named(Material.ARROW, "&7Powrót"));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Player p = (Player) e.getWhoClicked();
        if (!p.hasPermission("vouchery.admin")) {
            p.closeInventory();
            return;
        }
        int slot = e.getSlot();
        ClickType ct = e.getClick();

        if (h.type.equals("main")) {
            if (slot == 49) {
                ask(p, "Wpisz ID nowego vouchera (a-z, 0-9)", txt -> {
                    String nid = txt.toLowerCase().replaceAll("[^a-z0-9_]", "");
                    if (nid.isEmpty() || manager.exists(nid)) {
                        p.sendMessage(manager.msg("input-invalid"));
                        openMain(p);
                        return;
                    }
                    String b = "vouchers." + nid + ".";
                    var cfg = plugin.getConfig();
                    cfg.set(b + "name", "&f&l" + nid.toUpperCase());
                    cfg.set(b + "group", nid);
                    cfg.set(b + "days", 30);
                    cfg.set(b + "material", "BOOK");
                    cfg.set(b + "item-model", "");
                    cfg.set(b + "custom-model-data", 0);
                    cfg.set(b + "glow", true);
                    cfg.set(b + "broadcast", true);
                    cfg.set(b + "commands", new ArrayList<String>());
                    plugin.saveConfig();
                    openEditor(p, nid);
                });
            } else if (slot == 53) {
                plugin.reloadConfig();
                p.sendMessage(manager.msg("reload"));
                fillMain(h.inv);
            } else if (slot < 45 && e.getCurrentItem() != null) {
                String id = manager.getId(e.getCurrentItem());
                if (id == null) return;
                if (ct.isRightClick()) manager.give(p, id, 1, manager.days(id));
                else openEditor(p, id);
            }
            return;
        }

        String id = h.id;
        switch (slot) {
            case 10 -> {
                int d = manager.days(id);
                int delta = ct.isShiftClick() ? 7 : 1;
                d = ct.isRightClick() ? Math.max(0, d - delta) : d + delta;
                set(id, "days", d);
                fillEditor(h.inv, id);
            }
            case 11 -> ask(p, "Wpisz liczbę dni (0 = na stałe)", txt -> {
                int d = VoucherManager.parseInt(txt, -1);
                if (d < 0) p.sendMessage(manager.msg("input-invalid"));
                else set(id, "days", d);
                openEditor(p, id);
            });
            case 12 -> ask(p, "Wpisz nazwę grupy LuckPerms", txt -> {
                String g = txt.toLowerCase().trim();
                set(id, "group", g);
                if (LuckPermsProvider.get().getGroupManager().getGroup(g) == null) {
                    p.sendMessage(c("&eUwaga: grupa &f" + g + " &enie istnieje jeszcze w LuckPerms!"));
                }
                openEditor(p, id);
            });
            case 13 -> ask(p, "Wpisz nową nazwę rangi (np. &e&lVIP)", txt -> {
                set(id, "name", txt);
                openEditor(p, id);
            });
            case 14 -> ask(p, "Wpisz item model (np. vouchery:vip) lub - aby wyczyścić", txt -> {
                set(id, "item-model", txt.equals("-") ? "" : txt);
                openEditor(p, id);
            });
            case 15 -> ask(p, "Wpisz CustomModelData (0 = wyłączone)", txt -> {
                int v = VoucherManager.parseInt(txt, -1);
                if (v < 0) p.sendMessage(manager.msg("input-invalid"));
                else set(id, "custom-model-data", v);
                openEditor(p, id);
            });
            case 16 -> {
                set(id, "glow", !plugin.getConfig().getBoolean("vouchers." + id + ".glow", true));
                fillEditor(h.inv, id);
            }
            case 19 -> {
                set(id, "broadcast", !plugin.getConfig().getBoolean("vouchers." + id + ".broadcast", true));
                fillEditor(h.inv, id);
            }
            case 21 -> manager.give(p, id, ct.isShiftClick() ? 16 : 1, manager.days(id));
            case 22 -> ask(p, "Wpisz: nick [ilość] [dni]", txt -> {
                String[] a = txt.split("\\s+");
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null) {
                    p.sendMessage(manager.msg("player-offline"));
                } else {
                    int amount = Math.max(1, Math.min(64, a.length > 1 ? VoucherManager.parseInt(a[1], 1) : 1));
                    int days = Math.max(0, a.length > 2 ? VoucherManager.parseInt(a[2], manager.days(id)) : manager.days(id));
                    manager.give(t, id, amount, days);
                    p.sendMessage(manager.msg("gave", "%player%", t.getName(), "%id%", id, "%amount%", String.valueOf(amount)));
                }
                openEditor(p, id);
            });
            case 25 -> {
                if (ct == ClickType.SHIFT_LEFT) {
                    plugin.getConfig().set("vouchers." + id, null);
                    plugin.saveConfig();
                    openMain(p);
                }
            }
            case 31 -> openMain(p);
            default -> {
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Consumer<String> cb = pending.remove(e.getPlayer().getUniqueId());
        if (cb == null) return;
        e.setCancelled(true);
        String txt = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (txt.equalsIgnoreCase("anuluj")) p.sendMessage(manager.msg("cancelled"));
            else cb.accept(txt);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        pending.remove(e.getPlayer().getUniqueId());
    }
}
