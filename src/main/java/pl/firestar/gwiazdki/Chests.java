package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

/** Wbudowane skrzynki z animacja losowania (ruletka). */
final class Chests {
    private final Main plugin;
    private final NamespacedKey weightKey;
    private final Random rnd = new Random();
    private final Set<UUID> busy = new HashSet<>();

    Chests(Main plugin) {
        this.plugin = plugin;
        this.weightKey = new NamespacedKey(plugin, "waga");
    }

    List<ItemStack> loot(String id) {
        List<?> raw = plugin.data.getList("loot." + id);
        List<ItemStack> out = new ArrayList<>();
        if (raw != null) for (Object o : raw) if (o instanceof ItemStack it) out.add(it);
        return out;
    }

    int weight(ItemStack it) {
        if (!it.hasItemMeta()) return 10;
        Integer w = it.getItemMeta().getPersistentDataContainer().get(weightKey, PersistentDataType.INTEGER);
        return w == null ? 10 : Math.max(1, w);
    }

    void setWeight(ItemStack it, int w) {
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(weightKey, PersistentDataType.INTEGER, Math.max(1, w));
        it.setItemMeta(meta);
    }

    ItemStack clean(ItemStack it) {
        ItemStack c = it.clone();
        if (c.hasItemMeta()) {
            ItemMeta meta = c.getItemMeta();
            meta.getPersistentDataContainer().remove(weightKey);
            c.setItemMeta(meta);
        }
        return c;
    }

    int totalWeight(List<ItemStack> loot) { return loot.stream().mapToInt(this::weight).sum(); }

    private ItemStack roll(List<ItemStack> loot) {
        int r = rnd.nextInt(Math.max(1, totalWeight(loot)));
        for (ItemStack it : loot) {
            r -= weight(it);
            if (r < 0) return it;
        }
        return loot.get(loot.size() - 1);
    }

    private Component label(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta != null && meta.hasDisplayName()) return meta.displayName();
        return Component.translatable(it.translationKey());
    }

    /** free=true: bez zuzywania klucza (komenda admina). */
    boolean open(Player p, String id, boolean free) {
        UUID uid = p.getUniqueId();
        if (busy.contains(uid)) { plugin.msg(p, "<red>Skrzynka już się otwiera!"); return false; }
        List<ItemStack> loot = loot(id);
        if (loot.isEmpty()) { plugin.msg(p, "<red>Ta skrzynka nie ma jeszcze nagród. Zgłoś to administracji."); return false; }
        if (!free) {
            if (plugin.keys(uid, id) < 1) { plugin.msg(p, "<red>Nie masz klucza do tej skrzynki."); return false; }
            plugin.setKeys(uid, id, plugin.keys(uid, id) - 1);
            plugin.save();
        }
        ItemStack win = roll(loot);
        ItemStack gift = clean(win);
        p.getInventory().addItem(gift.clone()).values()
                .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        busy.add(uid);
        animate(p, id, loot, win, gift);
        return true;
    }

    private void animate(Player p, String id, List<ItemStack> loot, ItemStack win, ItemStack gift) {
        final int n = 34;
        List<ItemStack> strip = new ArrayList<>();
        for (int i = 0; i < n; i++) strip.add(clean(roll(loot)));
        strip.set(n - 5, gift.clone());

        Gui.Menu m = plugin.gui.menu(27, Gui.t("#FF9A3C", "#FF3C3C", "Otwieranie"));
        m.inv.setItem(4, Gui.plain(Material.HOPPER, "<yellow>▼"));
        m.inv.setItem(22, Gui.plain(Material.HOPPER, "<yellow>▲"));
        p.openInventory(m.inv);

        new BukkitRunnable() {
            int k = 0, wait = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.getOpenInventory().getTopInventory() != m.inv) {
                    finish(p, id, win, gift, false);
                    cancel();
                    return;
                }
                if (--wait > 0) return;
                for (int j = 0; j < 9; j++) m.inv.setItem(9 + j, strip.get(k + j));
                p.playSound(p.getLocation(), "ui.button.click", 0.6f, 0.8f + Math.min(1.0f, k * 0.04f));
                if (k >= n - 9) {
                    finish(p, id, win, gift, true);
                    cancel();
                    return;
                }
                k++;
                wait = k < 12 ? 2 : k < 18 ? 3 : k < 22 ? 5 : 8;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void finish(Player p, String id, ItemStack win, ItemStack gift, boolean shown) {
        busy.remove(p.getUniqueId());
        if (!p.isOnline()) return;
        Component name = label(gift);
        p.sendMessage(plugin.text(plugin.getConfig().getString("prefix", "") + "<gray>Wylosowano: <yellow>" + gift.getAmount() + "x ")
                .append(name.decoration(TextDecoration.ITALIC, false)));
        p.playSound(p.getLocation(), "entity.player.levelup", 1f, 1f);
        p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.06);
        Firework fw = p.getWorld().spawn(p.getLocation(), Firework.class);
        FireworkMeta meta = fw.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.STAR)
                .withColor(Color.ORANGE, Color.YELLOW).withFade(Color.RED).flicker(true).build());
        meta.setPower(0);
        fw.setFireworkMeta(meta);
        fw.detonate();
        if (weight(win) <= plugin.getConfig().getInt("rzadki-waga", 5)) {
            Bukkit.broadcast(plugin.text(plugin.getConfig().getString("prefix", "") + "<yellow>" + p.getName()
                    + " <gray>wylosował z " + Main.chestName(id) + "<gray>: <yellow>" + gift.getAmount() + "x ")
                    .append(name.decoration(TextDecoration.ITALIC, false)));
        }
    }
}
