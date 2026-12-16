package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.*;

/** Skrzynki jako przedmioty: otwieranie z animacja, wystawy w swiecie, wagi nagrod. */
final class Chests implements Listener {
    static final String TAG = "og_podglad";

    private final Main plugin;
    private final NamespacedKey weightKey, idKey;
    private final Random rnd = new Random();
    private final Set<UUID> busy = new HashSet<>();
    private double angle = 0;

    Chests(Main plugin) {
        this.plugin = plugin;
        this.weightKey = new NamespacedKey(plugin, "waga");
        this.idKey = new NamespacedKey(plugin, "skrzynka");
    }

    // ---------- przedmioty ----------
    static Material icon(String id) {
        return switch (id) {
            case "ognia" -> Material.CHEST;
            case "feniksa" -> Material.ENDER_CHEST;
            default -> Material.RED_SHULKER_BOX;
        };
    }

    ItemStack item(String id, int n) {
        ItemStack it = new ItemStack(icon(id), Math.max(1, n));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Gui.line(Main.chestName(id)));
        meta.lore(List.of(
                Gui.line("<dark_gray>≡ <gray>Skrzynka z eventu <gold>Ogniste Gwiazdki"),
                Gui.line("<dark_gray>≡ <gray>Wypadają z niej nagrody."),
                Component.empty(),
                Gui.line("<green>Kliknij <white>▶ <green>PPM, aby otworzyć")));
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    String idOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }

    void give(OfflinePlayer t, String id, int n) {
        Player on = t.getPlayer();
        if (on != null) {
            on.getInventory().addItem(item(id, n)).values()
                    .forEach(rest -> on.getWorld().dropItemNaturally(on.getLocation(), rest));
        } else {
            String path = "oczekujace." + t.getUniqueId() + "." + id;
            plugin.data.set(path, plugin.data.getInt(path) + n);
            plugin.save();
        }
    }

    int count(Player p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (id.equals(idOf(it))) n += it.getAmount();
        return n;
    }

    int take(Player p, String id, int n) {
        int left = n;
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length && left > 0; i++) {
            if (!id.equals(idOf(c[i]))) continue;
            int d = Math.min(left, c[i].getAmount());
            left -= d;
            if (c[i].getAmount() - d <= 0) p.getInventory().setItem(i, null);
            else c[i].setAmount(c[i].getAmount() - d);
        }
        return n - left;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        ConfigurationSection s = plugin.data.getConfigurationSection("oczekujace." + e.getPlayer().getUniqueId());
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            if (Main.validChest(id)) give(e.getPlayer(), id, s.getInt(id));
        }
        plugin.data.set("oczekujace." + e.getPlayer().getUniqueId(), null);
        plugin.msg(e.getPlayer(), "<green>Odebrano skrzynki, które czekały na Ciebie w ekwipunku!");
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        String id = idOf(e.getItem());
        if (id == null) return;
        e.setCancelled(true);
        if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) open(e.getPlayer(), id, true);
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        if (idOf(e.getItemInHand()) != null) e.setCancelled(true);
    }

    // ---------- wystawy w swiecie ----------
    private String typeOf(Entity en) {
        if (!en.getScoreboardTags().contains(TAG)) return null;
        for (String t : en.getScoreboardTags()) if (t.startsWith("og_typ_")) return t.substring(7);
        return null;
    }

    @EventHandler
    public void onClickShowcase(PlayerInteractEntityEvent e) {
        String id = typeOf(e.getRightClicked());
        if (id == null) return;
        e.setCancelled(true);
        plugin.gui.preview(e.getPlayer(), id, null);
    }

    @EventHandler
    public void onHitShowcase(EntityDamageByEntityEvent e) {
        String id = typeOf(e.getEntity());
        if (id == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) plugin.gui.preview(p, id, null);
    }

    void place(Player p, String id) {
        World w = p.getWorld();
        Location base = p.getLocation().getBlock().getLocation().add(0.5, 0, 0.5);
        String typ = "og_typ_" + id;
        w.spawn(base.clone().add(0, 1.3, 0), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(icon(id)));
            d.setPersistent(true);
            d.addScoreboardTag(TAG);
            d.addScoreboardTag(typ);
            d.setTransformation(new Transformation(new Vector3f(0, 0, 0), new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(1.6f, 1.6f, 1.6f), new AxisAngle4f()));
        });
        w.spawn(base.clone().add(0, 2.5, 0), TextDisplay.class, t -> {
            t.text(Main.MM.deserialize(Main.chestName(id) + "\n<gray>" + Main.sc("kliknij, aby sprawdzić drop")));
            t.setBillboard(Display.Billboard.CENTER);
            t.setShadowed(true);
            t.setPersistent(true);
            t.addScoreboardTag(TAG);
            t.addScoreboardTag(typ);
        });
        w.spawn(base, Interaction.class, i -> {
            i.setInteractionWidth(1.5f);
            i.setInteractionHeight(2.6f);
            i.setPersistent(true);
            i.addScoreboardTag(TAG);
            i.addScoreboardTag(typ);
        });
    }

    int removeNearby(Player p) {
        int n = 0;
        for (Entity en : p.getNearbyEntities(3, 3, 3)) {
            if (en.getScoreboardTags().contains(TAG)) { en.remove(); n++; }
        }
        return n;
    }

    /** Wolany co sekunde: obrot, unoszenie i iskry nad wystawami. */
    void spin() {
        angle += Math.PI / 2;
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                if (!d.getScoreboardTags().contains(TAG)) continue;
                d.setTransformation(new Transformation(new Vector3f(0, (float) (0.12 * Math.sin(angle)), 0),
                        new AxisAngle4f((float) angle, 0, 1, 0), new Vector3f(1.6f, 1.6f, 1.6f), new AxisAngle4f()));
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(20);
                w.spawnParticle(Particle.FLAME, d.getLocation(), 3, 0.35, 0.35, 0.35, 0.01);
            }
        }
    }

    // ---------- wagi ----------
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

    // ---------- otwieranie ----------
    /** consume=true: zabiera 1 skrzynke z glownej reki; false: za darmo (komenda admina). */
    boolean open(Player p, String id, boolean consume) {
        UUID uid = p.getUniqueId();
        if (busy.contains(uid)) { plugin.msg(p, "<red>Skrzynka już się otwiera!"); return false; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (consume && !id.equals(idOf(hand))) return false;
        List<ItemStack> loot = loot(id);
        if (loot.isEmpty()) { plugin.msg(p, "<red>Ta skrzynka nie ma jeszcze nagród. Zgłoś to administracji."); return false; }
        if (consume) {
            ItemStack rest = hand.clone();
            rest.setAmount(hand.getAmount() - 1);
            p.getInventory().setItemInMainHand(rest.getAmount() <= 0 ? null : rest);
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
        ItemStack chestIcon = Gui.plain(icon(id), Main.chestName(id));
        p.openInventory(m.inv);
        final int[] shake = {13, 12, 13, 14};

        new BukkitRunnable() {
            int tick = 0, k = 0, wait = 0;
            boolean roulette = false;

            @Override
            public void run() {
                if (!p.isOnline() || p.getOpenInventory().getTopInventory() != m.inv) {
                    finish(p, id, win, gift);
                    cancel();
                    return;
                }
                if (!roulette) {
                    if (tick % 4 == 0) {
                        for (int s = 12; s <= 14; s++) m.inv.setItem(s, null);
                        m.inv.setItem(shake[(tick / 4) % 4], chestIcon);
                        p.playSound(p.getLocation(), "block.note_block.hat", 0.8f, 0.6f + tick * 0.03f);
                        p.getWorld().spawnParticle(Particle.FLAME, p.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0.02);
                    }
                    tick++;
                    if (tick >= 28) {
                        roulette = true;
                        for (int s = 12; s <= 14; s++) m.inv.setItem(s, null);
                        m.inv.setItem(4, Gui.plain(Material.HOPPER, "<yellow>▼"));
                        m.inv.setItem(22, Gui.plain(Material.HOPPER, "<yellow>▲"));
                        p.playSound(p.getLocation(), "block.chest.open", 1f, 1f);
                    }
                    return;
                }
                if (--wait > 0) return;
                for (int j = 0; j < 9; j++) m.inv.setItem(9 + j, strip.get(k + j));
                p.playSound(p.getLocation(), "ui.button.click", 0.6f, 0.8f + Math.min(1.0f, k * 0.04f));
                if (k >= n - 9) {
                    finish(p, id, win, gift);
                    cancel();
                    return;
                }
                k++;
                wait = k < 12 ? 2 : k < 18 ? 3 : k < 22 ? 5 : 8;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void finish(Player p, String id, ItemStack win, ItemStack gift) {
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
