package pl.vouchery;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.data.TemporaryNodeMergeStrategy;
import net.luckperms.api.node.types.InheritanceNode;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class VoucherManager {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final VoucherPlugin plugin;
    private final NamespacedKey keyId, keyDays, keyGroup;

    public VoucherManager(VoucherPlugin plugin) {
        this.plugin = plugin;
        this.keyId = new NamespacedKey(plugin, "voucher_id");
        this.keyDays = new NamespacedKey(plugin, "voucher_days");
        this.keyGroup = new NamespacedKey(plugin, "voucher_group");
    }

    public static Component c(String s) {
        return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private ConfigurationSection sec(String id) {
        return plugin.getConfig().getConfigurationSection("vouchers." + id);
    }

    public boolean exists(String id) {
        return sec(id) != null;
    }

    public Set<String> ids() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("vouchers");
        return s == null ? new LinkedHashSet<>() : s.getKeys(false);
    }

    public int days(String id) {
        return sec(id).getInt("days", 30);
    }

    public String name(String id) {
        return sec(id).getString("name", id);
    }

    public Component msg(String key, String... kv) {
        String s = plugin.getConfig().getString("prefix", "")
                + plugin.getConfig().getString("messages." + key, "&cBrak wiadomosci: " + key);
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return c(s);
    }

    public String durationText(int d) {
        return d <= 0 ? "na stałe" : d == 1 ? "1 dzień" : d + " dni";
    }

    public ItemStack create(String id, int days, int amount) {
        ConfigurationSection s = sec(id);
        Material mat = Material.matchMaterial(s.getString("material", "BOOK"));
        if (mat == null) mat = Material.BOOK;
        ItemStack it = new ItemStack(mat, amount);
        ItemMeta meta = it.getItemMeta();

        String rank = s.getString("name", id);
        String dur = durationText(days);

        meta.displayName(c(plugin.getConfig().getString("item-name", "&7Voucher %rank%")
                .replace("%rank%", rank).replace("%duration%", dur)));
        List<String> lore = s.contains("lore") ? s.getStringList("lore") : plugin.getConfig().getStringList("lore");
        meta.lore(lore.stream().map(l -> c(l.replace("%rank%", rank).replace("%duration%", dur))).toList());

        String model = s.getString("item-model", "");
        if (model != null && !model.isBlank()) {
            NamespacedKey k = NamespacedKey.fromString(model.trim());
            if (k != null) meta.setItemModel(k);
        }
        int cmd = s.getInt("custom-model-data", 0);
        if (cmd > 0) {
            CustomModelDataComponent comp = meta.getCustomModelDataComponent();
            comp.setFloats(List.of((float) cmd));
            meta.setCustomModelDataComponent(comp);
        }
        if (s.getBoolean("glow", true)) meta.setEnchantmentGlintOverride(true);

        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyId, PersistentDataType.STRING, id);
        pdc.set(keyDays, PersistentDataType.INTEGER, days);
        pdc.set(keyGroup, PersistentDataType.STRING, s.getString("group", id));

        it.setItemMeta(meta);
        return it;
    }

    public String getId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(keyId, PersistentDataType.STRING);
    }

    public void give(Player p, String id, int amount, int days) {
        p.getInventory().addItem(create(id, days, amount))
                .values().forEach(left -> p.getWorld().dropItemNaturally(p.getLocation(), left));
    }

    public void redeem(Player p, ItemStack item) {
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String id = pdc.get(keyId, PersistentDataType.STRING);
        String group = pdc.get(keyGroup, PersistentDataType.STRING);
        Integer daysObj = pdc.get(keyDays, PersistentDataType.INTEGER);
        if (id == null || group == null || daysObj == null) {
            p.sendMessage(msg("invalid-voucher"));
            return;
        }
        final int days = daysObj;

        LuckPerms lp = LuckPermsProvider.get();
        if (lp.getGroupManager().getGroup(group) == null) {
            p.sendMessage(msg("no-group", "%group%", group));
            return;
        }

        item.setAmount(item.getAmount() - 1);

        ConfigurationSection s = sec(id);
        String rank = s != null ? s.getString("name", group) : group;
        String dur = durationText(days);

        lp.getUserManager().modifyUser(p.getUniqueId(), user -> {
            InheritanceNode.Builder b = InheritanceNode.builder(group);
            if (days > 0) {
                b.expiry(Duration.ofDays(days));
                user.data().add(b.build(), TemporaryNodeMergeStrategy.ADD_NEW_DURATION_TO_EXISTING);
            } else {
                user.data().add(b.build());
            }
        });

        p.sendMessage(msg("redeemed", "%rank%", rank, "%duration%", dur));
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
        p.showTitle(Title.title(
                c(plugin.getConfig().getString("redeem-title", "&a&lVOUCHER")),
                c(plugin.getConfig().getString("redeem-subtitle", "%rank%")
                        .replace("%rank%", rank).replace("%duration%", dur))));

        if (s != null) {
            if (s.getBoolean("broadcast", true)) {
                Bukkit.broadcast(msg("redeemed-broadcast", "%player%", p.getName(), "%rank%", rank, "%duration%", dur));
            }
            for (String cmd : s.getStringList("commands")) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("%player%", p.getName()));
            }
        }
    }
}
