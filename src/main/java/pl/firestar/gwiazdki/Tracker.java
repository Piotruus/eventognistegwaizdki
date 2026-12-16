package pl.firestar.gwiazdki;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.entity.EnderPearl;
import org.bukkit.inventory.EquipmentSlot;

import java.net.InetSocketAddress;
import java.util.*;

final class Tracker implements Listener {
    private static final class Fight { long last; boolean a, b, counted; }

    private final Main plugin;
    private final Map<String, Fight> fights = new HashMap<>();
    private final Map<String, Deque<Long>> history = new HashMap<>();
    private final Map<UUID, Integer> streak = new HashMap<>();
    private final Map<UUID, Double> damage = new HashMap<>();
    private final Map<UUID, Location> lastLoc = new HashMap<>();
    private final Map<UUID, Long> lastMove = new HashMap<>();
    private final Map<UUID, Integer> seconds = new HashMap<>();

    Tracker(Main plugin) { this.plugin = plugin; }

    /** Co sekunde: liczy czas gry bez AFK. */
    void tick() {
        long now = System.currentTimeMillis();
        long afk = plugin.getConfig().getInt("anty-oszust.afk-sekundy", 180) * 1000L;
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Location loc = p.getLocation();
            if (!loc.equals(lastLoc.put(id, loc))) lastMove.put(id, now);
            if (now - lastMove.getOrDefault(id, now) > afk) continue;
            if (seconds.merge(id, 1, Integer::sum) >= 60) {
                seconds.put(id, 0);
                plugin.advance(p, Type.CZAS, 1, false);
            }
        }
    }

    private boolean sameIp(Player a, Player b) {
        if (!plugin.getConfig().getBoolean("anty-oszust.blokuj-to-samo-ip", true)) return false;
        InetSocketAddress x = a.getAddress(), y = b.getAddress();
        return x != null && y != null && x.getAddress().equals(y.getAddress());
    }

    /** Limit liczenia tego samego przeciwnika w ciagu godziny. */
    private boolean allow(String key) {
        long now = System.currentTimeMillis();
        Deque<Long> q = history.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!q.isEmpty() && now - q.peekFirst() > 3_600_000L) q.pollFirst();
        if (q.size() >= plugin.getConfig().getInt("anty-oszust.ten-sam-gracz-na-godzine", 3)) return false;
        q.add(now);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        boolean arrow = false;
        if (e.getDamager() instanceof Player p) attacker = p;
        else if (e.getDamager() instanceof AbstractArrow a && !(a instanceof Trident) && a.getShooter() instanceof Player p) {
            attacker = p;
            arrow = true;
        }
        if (attacker == null || attacker.equals(victim) || sameIp(attacker, victim) || !plugin.active()) return;

        if (!arrow && victim.isBlocking() && attacker.getInventory().getItemInMainHand().getType().name().endsWith("_AXE")) {
            plugin.advance(attacker, Type.TARCZE, 1, false);
        }
        double dmg = Math.min(e.getFinalDamage(), victim.getHealth() + victim.getAbsorptionAmount());
        if (dmg <= 0) return;
        if (arrow) plugin.advance(attacker, Type.STRZALY, 1, false);
        plugin.advance(attacker, Type.TRAFIENIA, 1, false);

        double hearts = damage.getOrDefault(attacker.getUniqueId(), 0.0) + dmg / 2.0;
        int whole = (int) hearts;
        damage.put(attacker.getUniqueId(), hearts - whole);
        plugin.advance(attacker, Type.OBRAZENIA, whole, false);

        fight(attacker, victim);
    }

    /** Walka = obaj gracze zadali sobie obrazenia; nowa po 30 s spokoju. */
    private void fight(Player attacker, Player victim) {
        boolean first = attacker.getUniqueId().compareTo(victim.getUniqueId()) < 0;
        String key = first ? attacker.getUniqueId() + ":" + victim.getUniqueId()
                : victim.getUniqueId() + ":" + attacker.getUniqueId();
        long now = System.currentTimeMillis();
        Fight f = fights.computeIfAbsent(key, k -> new Fight());
        if (now - f.last > 30_000L) { f.a = false; f.b = false; f.counted = false; }
        f.last = now;
        if (first) f.a = true; else f.b = true;
        if (f.a && f.b && !f.counted) {
            f.counted = true;
            if (allow("walka:" + key)) {
                plugin.advance(attacker, Type.WALKI, 1, false);
                plugin.advance(victim, Type.WALKI, 1, false);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity(), killer = victim.getKiller();
        streak.remove(victim.getUniqueId());
        if (killer == null || killer.equals(victim) || sameIp(killer, victim) || !plugin.active()) return;
        if (!allow("kill:" + killer.getUniqueId() + ":" + victim.getUniqueId())) return;
        String hand = killer.getInventory().getItemInMainHand().getType().name();
        plugin.advance(killer, Type.ZABOJSTWA, 1, false);
        if (hand.endsWith("_AXE")) plugin.advance(killer, Type.TOPOR, 1, false);
        if (hand.endsWith("_SWORD")) plugin.advance(killer, Type.MIECZ, 1, false);
        plugin.advance(killer, Type.SERIA, streak.merge(killer.getUniqueId(), 1, Integer::sum), true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        Material t = e.getItem().getType();
        if (t == Material.ENCHANTED_GOLDEN_APPLE) plugin.advance(e.getPlayer(), Type.KOXY, 1, false);
        if (t == Material.GOLDEN_APPLE) plugin.advance(e.getPlayer(), Type.GAPPLE, 1, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTotem(EntityResurrectEvent e) {
        if (e.getEntity() instanceof Player p) plugin.advance(p, Type.TOTEMY, 1, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        plugin.advance(e.getPlayer(), Type.BLOKI, 1, false);
        if (e.getBlockPlaced().getType() == Material.COBWEB) plugin.advance(e.getPlayer(), Type.PAJECZYNY_POSTAW, 1, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.COBWEB) plugin.advance(e.getPlayer(), Type.PAJECZYNY_ZNISZCZ, 1, false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.useItemInHand() == org.bukkit.event.Event.Result.DENY) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (e.getItem() != null && e.getItem().getType() == Material.FIREWORK_ROCKET) plugin.advance(e.getPlayer(), Type.FAJERWERKI, 1, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof EnderPearl pearl && pearl.getShooter() instanceof Player p) plugin.advance(p, Type.PERLY, 1, false);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        lastLoc.remove(id);
        lastMove.remove(id);
    }
}
