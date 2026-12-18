package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import java.time.Duration;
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

    /** Własny model skrzynki z texturepacka (tylko gdy texturepack włączony). */
    ItemStack skin(ItemStack it, String id) { return skin(it, id, false); }

    ItemStack skin(ItemStack it, String id, boolean open) {
        if (!plugin.getConfig().getBoolean("texturepack.wlacz", false)) return it;
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("og", "chest_" + id + (open ? "_open" : "")));
        it.setItemMeta(meta);
        return it;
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
        return skin(it, id);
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
            d.setItemStack(skin(new ItemStack(icon(id)), id));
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

    private record Theme(Color a, Color b, Color fade, Particle main, Particle spark, String hex) {}

    private Theme theme(String id) {
        return switch (id) {
            case "ognia" -> new Theme(Color.ORANGE, Color.RED, Color.YELLOW, Particle.FLAME, Particle.LAVA, "#FF9A3C");
            case "feniksa" -> new Theme(Color.fromRGB(0xFF3C3C), Color.fromRGB(0xFFC93C), Color.ORANGE, Particle.FLAME, Particle.FIREWORK, "#FF5A3C");
            default -> new Theme(Color.YELLOW, Color.WHITE, Color.ORANGE, Particle.END_ROD, Particle.FIREWORK, "#FFD84A");
        };
    }

    private void spin(ItemDisplay d, float angle, float scale, float lift) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(2);
        d.setTransformation(new Transformation(new Vector3f(0, lift, 0), new AxisAngle4f(angle, 0, 1, 0),
                new Vector3f(scale, scale, scale), new AxisAngle4f(0, 0, 0, 1)));
    }

    private static String bar(int filled, int total) {
        return "<dark_gray>[<gold>" + "█".repeat(Math.max(0, filled)) + "<gray>" + "░".repeat(Math.max(0, total - filled)) + "<dark_gray>]";
    }

    private void fireworks(Location l, Theme th, int count) {
        for (int i = 0; i < count; i++) {
            Location at = l.clone().add((Math.random() - 0.5) * 2, 0.5 + i * 0.3, (Math.random() - 0.5) * 2);
            Firework fw = l.getWorld().spawn(at, Firework.class);
            FireworkMeta meta = fw.getFireworkMeta();
            meta.addEffect(FireworkEffect.builder().with(i % 2 == 0 ? FireworkEffect.Type.STAR : FireworkEffect.Type.BALL_LARGE)
                    .withColor(th.a(), th.b()).withFade(th.fade()).flicker(true).trail(true).build());
            meta.setPower(0);
            fw.setFireworkMeta(meta);
            fw.detonate();
        }
    }

    private void animate(Player p, String id, List<ItemStack> loot, ItemStack win, ItemStack gift) {
        final int n = 34;
        List<ItemStack> strip = new ArrayList<>();
        for (int i = 0; i < n; i++) strip.add(clean(roll(loot)));
        strip.set(n - 5, gift.clone());

        final Theme th = theme(id);
        final World w = p.getWorld();
        org.bukkit.util.Vector dir = p.getEyeLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-4) dir = new org.bukkit.util.Vector(0, 0, 1);
        dir.normalize();
        final Location base = p.getLocation().clone().add(dir.multiply(2.6));
        final Location center = base.clone().add(0, 1.3, 0);
        final ItemDisplay disp = w.spawn(center, ItemDisplay.class, d -> {
            d.setItemStack(skin(new ItemStack(icon(id)), id));
            d.setPersistent(false);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(2f);
        });
        spin(disp, 0, 0.4f, 0);

        Gui.Menu m = plugin.gui.menu(27, Gui.t("#FF9A3C", "#FF3C3C", "Otwieranie"));
        final int charge = 46;
        final Component chestName = plugin.text(Main.chestName(id));

        new BukkitRunnable() {
            int tick = 0, k = 0, wait = 0;
            boolean roulette = false;

            @Override
            public void run() {
                if (!p.isOnline()) {
                    disp.remove();
                    finish(p, id, win, gift, base, th, null);
                    cancel();
                    return;
                }
                if (!roulette) {
                    // ---- faza 1: ladowanie ----
                    double t = tick / (double) charge;
                    float angle = (float) (tick * tick * 0.012);
                    float scale = (float) (0.4 + 0.8 * t);
                    float lift = (float) (Math.sin(tick * 0.3) * 0.06);
                    if (tick % 2 == 0) spin(disp, angle, scale, lift);
                    // helisa czastek
                    for (int a = 0; a < 3; a++) {
                        double ang = tick * 0.55 + a * (Math.PI * 2 / 3);
                        double rad = 1.5 - t * 0.7;
                        double y = 0.1 + t * 2.3;
                        w.spawnParticle(th.main(), base.clone().add(Math.cos(ang) * rad, y, Math.sin(ang) * rad), 1, 0, 0, 0, 0);
                    }
                    if (tick % 3 == 0) w.spawnParticle(th.spark(), center, 2, 0.4, 0.4, 0.4, 0.02);
                    if (tick % 4 == 0) {
                        p.playSound(center, "block.note_block.chime", 0.9f, 0.5f + (float) t * 1.5f);
                        p.playSound(center, "block.note_block.bass", 0.7f, 0.5f + (float) t);
                    }
                    if (tick == 0) p.playSound(center, "block.beacon.activate", 0.8f, 1.6f);
                    int filled = (int) Math.round(t * 20);
                    p.sendActionBar(plugin.text(th.hex() == null ? "" : "<" + th.hex() + ">" + Main.sc("Otwieranie") + " " + bar(filled, 20)));
                    if (tick % 10 == 0) p.addPotionEffect(new org.bukkit.potion.PotionEffect(
                            org.bukkit.potion.PotionEffectType.SLOWNESS, 14, 9, false, false, false));
                    tick++;
                    if (tick >= charge) {
                        roulette = true;
                        disp.setItemStack(skin(new ItemStack(icon(id)), id, true));
                        spin(disp, 0, 1.5f, 0.15f);
                        w.spawnParticle(Particle.EXPLOSION, center, 1);
                        w.spawnParticle(th.spark(), center, 80, 0.7, 0.7, 0.7, 0.18);
                        w.spawnParticle(th.main(), center, 60, 0.5, 0.5, 0.5, 0.12);
                        p.playSound(center, "block.chest.open", 1.2f, 0.9f);
                        p.playSound(center, "entity.firework_rocket.blast", 1f, 1f);
                        p.playSound(center, "entity.player.levelup", 0.7f, 0.6f);
                        p.showTitle(Title.title(chestName, plugin.text("<gray>" + Main.sc("Losowanie nagrody..."))
                                , Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(300))));
                        p.openInventory(m.inv);
                        for (int s = 12; s <= 14; s++) m.inv.setItem(s, null);
                        m.inv.setItem(4, Gui.plain(Material.HOPPER, "<yellow>▼"));
                        m.inv.setItem(22, Gui.plain(Material.HOPPER, "<yellow>▲"));
                    }
                    return;
                }
                // ---- faza 2: ruletka ----
                if (p.getOpenInventory().getTopInventory() != m.inv) {
                    disp.remove();
                    finish(p, id, win, gift, base, th, null);
                    cancel();
                    return;
                }
                if (--wait > 0) {
                    if (tick++ % 3 == 0) w.spawnParticle(th.main(), center, 2, 0.5, 0.5, 0.5, 0.02);
                    return;
                }
                for (int j = 0; j < 9; j++) m.inv.setItem(9 + j, strip.get(k + j));
                p.playSound(p.getLocation(), "ui.button.click", 0.6f, 0.8f + Math.min(1.0f, k * 0.04f));
                w.spawnParticle(th.spark(), center, 3, 0.4, 0.4, 0.4, 0.05);
                spin(disp, (float) (k * 0.15), 1.5f - Math.min(0.3f, k * 0.01f), 0.15f);
                if (k >= n - 9) {
                    cancel();
                    p.closeInventory();
                    finish(p, id, win, gift, base, th, disp);
                    return;
                }
                k++;
                wait = k < 12 ? 2 : k < 18 ? 3 : k < 22 ? 5 : 8;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void finish(Player p, String id, ItemStack win, ItemStack gift, Location base, Theme th, ItemDisplay disp) {
        busy.remove(p.getUniqueId());
        boolean rare = weight(win) <= plugin.getConfig().getInt("rzadki-waga", 5);
        Component name = label(gift).decoration(TextDecoration.ITALIC, false);
        Location center = base.clone().add(0, 1.4, 0);
        World w = base.getWorld();
        if (disp != null && disp.isValid()) {
            disp.setItemStack(gift.clone());
            spin(disp, 0, 1.3f, 0.5f);
            w.spawnParticle(th.spark(), center, 120, 0.8, 0.8, 0.8, 0.2);
            w.spawnParticle(Particle.TOTEM_OF_UNDYING, center, 60, 0.6, 0.8, 0.6, 0.3);
            // wirujacy nagroda przez 3 s
            new BukkitRunnable() {
                int t = 0;
                @Override public void run() {
                    if (!disp.isValid()) { cancel(); return; }
                    if (t >= 70) { disp.remove(); cancel(); return; }
                    if (t % 2 == 0) spin(disp, (float) (t * 0.2), 1.3f, (float) (0.5 + Math.sin(t * 0.2) * 0.1));
                    w.spawnParticle(th.main(), center.clone().add(Math.cos(t * 0.4) * 0.9, (t % 20) * 0.05, Math.sin(t * 0.4) * 0.9), 1, 0, 0, 0, 0);
                    t++;
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }
        if (!p.isOnline()) return;
        p.sendMessage(plugin.text(plugin.getConfig().getString("prefix", "") + "<gray>Wylosowano: <yellow>" + gift.getAmount() + "x ")
                .append(name));
        p.showTitle(Title.title(name, plugin.text((rare ? "<gold><bold>" + Main.sc("Rzadka nagroda!") : "<gray>" + Main.sc("Gratulacje!"))
                        + " <yellow>x" + gift.getAmount()),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2600), Duration.ofMillis(500))));
        p.playSound(center, "entity.player.levelup", 1f, 1f);
        p.playSound(center, "entity.firework_rocket.twinkle", 1f, 1f);
        fireworks(base, th, rare ? 4 : 1);
        if (rare) {
            p.playSound(center, "ui.toast.challenge_complete", 1f, 1f);
            w.strikeLightningEffect(base);
            Bukkit.broadcast(plugin.text(plugin.getConfig().getString("prefix", "") + "<yellow>" + p.getName()
                    + " <gray>wylosował z " + Main.chestName(id) + "<gray>: <yellow>" + gift.getAmount() + "x ")
                    .append(name));
        }
    }
}
