package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class Main extends JavaPlugin {
    static final int DAYS = 7, TOTAL = 28, LEVELS = 10;
    static final MiniMessage MM = MiniMessage.miniMessage();

    private File dataFile;
    YamlConfiguration data;
    final Map<String, Mission> missions = new LinkedHashMap<>();
    Gui gui;
    Hud hud;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadMissions();
        gui = new Gui(this);
        hud = new Hud(this);
        Tracker tracker = new Tracker(this);
        Commands commands = new Commands(this);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(tracker, this);
        getCommand("gwiazdki").setExecutor(commands);
        getCommand("gwiazdki").setTabCompleter(commands);
        getServer().getScheduler().runTaskTimer(this, () -> {
            tracker.tick();
            Bukkit.getOnlinePlayers().forEach(hud::update);
        }, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, this::save, 1200L, 1200L);
    }

    @Override
    public void onDisable() {
        if (gui != null) gui.closeAll();
        if (data != null) save();
    }

    void reload() {
        reloadConfig();
        loadMissions();
    }

    void loadMissions() {
        missions.clear();
        for (int d = 1; d <= DAYS; d++) {
            List<String> list = getConfig().getStringList("misje." + d);
            for (int i = 0; i < Math.min(4, list.size()); i++) {
                try {
                    String[] p = list.get(i).split(":");
                    Mission m = new Mission(d, i, Type.valueOf(p[0].toUpperCase(Locale.ROOT)),
                            Math.max(1, Integer.parseInt(p[1])), p[2].equalsIgnoreCase("latwa"));
                    missions.put(m.key(), m);
                } catch (RuntimeException ex) {
                    getLogger().warning("Zla misja w dniu " + d + ": " + list.get(i));
                }
            }
        }
    }

    void save() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Nie zapisano data.yml: " + e.getMessage());
        }
    }

    // ---------- czas eventu ----------
    ZoneId zone() { return ZoneId.of(getConfig().getString("strefa", "Europe/Warsaw")); }

    /** 0 = nie wystartowal, 1-7 = dzien eventu, >7 = koniec */
    int day() {
        String start = data.getString("start");
        if (start == null) return 0;
        return (int) ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.now(zone())) + 1;
    }

    boolean active() { int d = day(); return d >= 1 && d <= DAYS; }

    void start() {
        data.set("start", LocalDate.now(zone()).toString());
        data.set("gracze", null);
        save();
    }

    /** Konczy event; postep i karnet zostaja do nastepnego startu. */
    void stop() {
        if (!active()) return;
        data.set("start", LocalDate.now(zone()).minusDays(DAYS).toString());
        save();
    }

    String timeLeft() {
        if (!active()) return "Event nie trwa";
        ZonedDateTime now = ZonedDateTime.now(zone());
        Duration d = Duration.between(now, now.toLocalDate().plusDays(DAYS - day() + 1).atStartOfDay(zone()));
        return d.toDays() + "d " + d.toHoursPart() + "h " + d.toMinutesPart() + "min";
    }

    // ---------- dane gracza ----------
    ConfigurationSection player(UUID id) {
        ConfigurationSection s = data.getConfigurationSection("gracze." + id);
        return s != null ? s : data.createSection("gracze." + id);
    }

    int progress(UUID id, Mission m) { return Math.min(m.amount(), player(id).getInt("postep." + m.key())); }

    boolean done(UUID id, Mission m) { return player(id).getBoolean("zrobione." + m.key()); }

    int stars(UUID id) { return Math.max(0, Math.min(TOTAL, player(id).getInt("gwiazdki"))); }

    int exp(UUID id) { return player(id).getInt("exp"); }

    int level(UUID id) { return Math.min(LEVELS, exp(id) / Math.max(1, getConfig().getInt("exp-na-poziom", 350))); }

    boolean premium(Player p) { return p.hasPermission("gwiazdki.premium") || player(p.getUniqueId()).getBoolean("premium"); }

    void addStars(Player p, int n) {
        UUID id = p.getUniqueId();
        player(id).set("gwiazdki", Math.max(0, Math.min(TOTAL, stars(id) + n)));
        checkStarRewards(p);
    }

    private void checkStarRewards(Player p) {
        ConfigurationSection s = player(p.getUniqueId());
        if (stars(p.getUniqueId()) >= 14 && !s.getBoolean("odebrane.feniksa")) {
            s.set("odebrane.feniksa", true);
            chest(p, "feniksa", "<gradient:#FF2D75:#FF9D00><bold>Skrzynka Feniksa</bold></gradient>");
        }
        if (stars(p.getUniqueId()) >= TOTAL && !s.getBoolean("odebrane.gwiazdkowa")) {
            s.set("odebrane.gwiazdkowa", true);
            chest(p, "gwiazdkowa", "<gradient:#FFF27A:#7AE7FF><bold>Skrzynka Gwiazdkowa</bold></gradient>");
            Bukkit.broadcast(text(getConfig().getString("prefix", "") + "<yellow>" + p.getName()
                    + " <gray>zebrał wszystkie 28 gwiazdek!"));
        }
    }

    private void chest(Player p, String id, String name) {
        run(p, getConfig().getStringList("skrzynki." + id));
        msg(p, "Zdobywasz: " + name);
    }

    void run(Player p, List<String> commands) {
        for (String c : commands) {
            if (c == null || c.isBlank()) continue;
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", p.getName()));
        }
    }

    /**
     * Dodaje postep do jednej misji danego typu: najpierw dzisiejszej, potem najstarszej zaleglej.
     * best=true (seria) ustawia najlepszy wynik zamiast dodawac.
     */
    void advance(Player p, Type type, int n, boolean best) {
        if (!active() || n <= 0) return;
        UUID id = p.getUniqueId();
        int today = day();
        Mission target = missions.values().stream()
                .filter(m -> m.type() == type && m.day() <= today && !done(id, m))
                .min(Comparator.comparingInt((Mission m) -> m.day() == today ? 0 : m.day()))
                .orElse(null);
        if (target == null) return;
        int old = player(id).getInt("postep." + target.key());
        int now = best ? Math.max(old, n) : old + n;
        player(id).set("postep." + target.key(), now);
        if (now >= target.amount()) complete(p, target);
        else p.sendActionBar(text("<gold>" + target.type().title + " <white>" + now + "/" + target.amount()));
    }

    private void complete(Player p, Mission m) {
        UUID id = p.getUniqueId();
        ConfigurationSection s = player(id);
        s.set("zrobione." + m.key(), true);
        int exp = getConfig().getInt(m.easy() ? "exp-latwa" : "exp-trudna");
        s.set("exp", exp(id) + exp);
        addStars(p, 1);
        msg(p, "<green>Ukończono misję <white>" + m.type().text(m.amount()) + "</white>! <yellow>★ "
                + stars(id) + "/" + TOTAL + " <aqua>+" + exp + " EXP");
        p.playSound(p.getLocation(), "entity.player.levelup", 1f, 1.4f);
        p.showTitle(net.kyori.adventure.title.Title.title(
                text("<gradient:#FF3D00:#FFD600><bold>MISJA WYKONANA"),
                text("<yellow>★ " + stars(id) + "/" + TOTAL)));
        boolean wholeDay = missions.values().stream().filter(x -> x.day() == m.day()).allMatch(x -> done(id, x));
        if (wholeDay && !s.getBoolean("odebrane.dzien" + m.day())) {
            s.set("odebrane.dzien" + m.day(), true);
            chest(p, "ognia", "<gradient:#FF8A00:#FF2400><bold>Skrzynka Ognia</bold></gradient>");
        }
        save();
    }

    // ---------- karnet ----------
    ItemStack[] passItems(int level) {
        List<?> list = data.getList("karnet.itemy." + level);
        return list == null ? new ItemStack[0] : list.stream().filter(ItemStack.class::isInstance)
                .map(ItemStack.class::cast).toArray(ItemStack[]::new);
    }

    List<String> passCommands(int level) { return data.getStringList("karnet.komendy." + level); }

    void claim(Player p, int level) {
        ConfigurationSection s = player(p.getUniqueId());
        if (!premium(p)) { msg(p, "<red>Potrzebujesz karnetu Premium."); return; }
        if (level(p.getUniqueId()) < level) { msg(p, "<red>Nie masz jeszcze tego poziomu."); return; }
        if (s.getBoolean("karnet." + level)) { msg(p, "<gray>Ta nagroda jest już odebrana."); return; }
        ItemStack[] items = passItems(level);
        List<String> commands = passCommands(level);
        if (items.length == 0 && commands.isEmpty()) { msg(p, "<gray>Ten poziom nie ma jeszcze nagrody."); return; }
        s.set("karnet." + level, true);
        save();
        for (ItemStack item : items) {
            p.getInventory().addItem(item.clone()).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
        run(p, commands);
        msg(p, "<green>Odebrano nagrodę za poziom " + level + "!");
    }

    Component text(String s) { return MM.deserialize(s); }

    void msg(org.bukkit.command.CommandSender to, String s) {
        to.sendMessage(text(getConfig().getString("prefix", "") + s));
    }
}
