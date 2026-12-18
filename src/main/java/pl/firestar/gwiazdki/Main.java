package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

public final class Main extends JavaPlugin {
    static final int DAYS = 7, TOTAL = 28, LEVELS = 10;
    static final String[] CHESTS = {"ognia", "feniksa", "gwiazdkowa"};
    static final MiniMessage MM = MiniMessage.miniMessage();

    private static final String SC_FROM = "abcdefghijklmnopqrstuvwxyząćęłńóśźż";
    private static final String SC_TO = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢᴀᴄᴇʟɴᴏꜱᴢᴢ";

    private File dataFile;
    YamlConfiguration data;
    final Map<String, Mission> missions = new LinkedHashMap<>();
    Gui gui;
    Hud hud;
    Chests chests;
    PackServer pack;
    double expMult = 1.0;
    long expMultUntil = 0;

    /** Zamienia zwykly tekst na male kapitaliki (bez tagow MiniMessage!). */
    static String sc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            int i = SC_FROM.indexOf(c);
            b.append(i >= 0 && i < SC_TO.length() ? SC_TO.charAt(i) : c);
        }
        return b.toString();
    }

    static boolean validChest(String id) { return Arrays.asList(CHESTS).contains(id); }

    static String chestName(String id) {
        return switch (id) {
            case "ognia" -> "<gradient:#FF8A00:#FF2400><bold>" + sc("Skrzynka Ognia") + "</bold></gradient>";
            case "feniksa" -> "<gradient:#FF2D75:#FF9D00><bold>" + sc("Skrzynka Feniksa") + "</bold></gradient>";
            default -> "<gradient:#FFF27A:#7AE7FF><bold>" + sc("Skrzynka Gwiazdkowa") + "</bold></gradient>";
        };
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        loadMissions();
        chests = new Chests(this);
        gui = new Gui(this);
        hud = new Hud(this);
        Tracker tracker = new Tracker(this);
        Commands commands = new Commands(this);
        if (getConfig().getBoolean("texturepack.wlacz", false) && getConfig().getBoolean("texturepack.wbudowana", true)) {
            if (getConfig().getString("texturepack.adres", "").isBlank()) {
                getLogger().warning("texturepack.adres jest pusty - wpisz IP lub domene serwera, inaczej paczka nie zadziala.");
            } else {
                try {
                    pack = new PackServer();
                    pack.start(this);
                } catch (Throwable t) {
                    pack = null;
                    getLogger().warning("Nie uruchomiono serwera paczki (port zajety lub brak modulu HTTP): " + t.getMessage());
                }
            }
        }
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(tracker, this);
        getServer().getPluginManager().registerEvents(chests, this);
        getServer().getScheduler().runTaskTimer(this, chests::spin, 20L, 20L);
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
        if (pack != null) pack.stop();
        if (gui != null) gui.closeAll();
        if (data != null) save();
    }

    void reload() {
        reloadConfig();
        loadMissions();
    }

    String mode() {
        String m = getConfig().getString("tryb", "anarchia").toLowerCase(Locale.ROOT);
        return m.equals("skypvp") ? "skypvp" : "anarchia";
    }

    String modeName() { return mode().equals("skypvp") ? "SkyPvP" : "Anarchia"; }

    void setMode(String mode) {
        getConfig().set("tryb", mode);
        saveConfig();
        loadMissions();
    }

    void loadMissions() {
        missions.clear();
        for (int d = 1; d <= DAYS; d++) {
            List<String> list = getConfig().getStringList("misje." + mode() + "." + d);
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

    /** Start nowej edycji: czyści postęp, ale zostawia klucze i status Premium. */
    void start() {
        data.set("start", LocalDate.now(zone()).toString());
        ConfigurationSection all = data.getConfigurationSection("gracze");
        if (all != null) {
            for (String id : all.getKeys(false)) {
                for (String k : new String[]{"postep", "zrobione", "gwiazdki", "exp", "odebrane", "karnet", "serie", "gw", "kupione"}) {
                    data.set("gracze." + id + "." + k, null);
                }
            }
        }
        save();
    }

    void stop() {
        if (!active()) return;
        data.set("start", LocalDate.now(zone()).minusDays(DAYS).toString());
        save();
    }

    void setDay(int day) {
        data.set("start", LocalDate.now(zone()).minusDays(Math.max(1, Math.min(DAYS, day)) - 1).toString());
        save();
    }

    String timeLeft() {
        if (!active()) return "Event nie trwa";
        ZonedDateTime now = ZonedDateTime.now(zone());
        Duration d = Duration.between(now, now.toLocalDate().plusDays(DAYS - day() + 1).atStartOfDay(zone()));
        return d.toDays() + "d " + d.toHoursPart() + "h " + d.toMinutesPart() + "min";
    }

    String untilMidnight() {
        ZonedDateTime now = ZonedDateTime.now(zone());
        Duration d = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(zone()));
        return d.toHours() + "h " + d.toMinutesPart() + "min";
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

    int stat(UUID id, Type t) { return player(id).getInt("stat." + t.name()); }

    double mult() { return System.currentTimeMillis() < expMultUntil ? expMult : 1.0; }

    void addStars(Player p, int n) {
        UUID id = p.getUniqueId();
        player(id).set("gwiazdki", Math.max(0, Math.min(TOTAL, stars(id) + n)));
        checkStarRewards(p);
    }

    private void checkStarRewards(Player p) {
        ConfigurationSection s = player(p.getUniqueId());
        if (stars(p.getUniqueId()) >= 14 && !s.getBoolean("odebrane.feniksa")) {
            s.set("odebrane.feniksa", true);
            reward(p, "feniksa");
        }
        if (stars(p.getUniqueId()) >= TOTAL && !s.getBoolean("odebrane.gwiazdkowa")) {
            s.set("odebrane.gwiazdkowa", true);
            reward(p, "gwiazdkowa");
            Bukkit.broadcast(text(getConfig().getString("prefix", "") + "<yellow>" + p.getName()
                    + " <gray>zebrał wszystkie 28 gwiazdek!"));
        }
    }

    /** Nagroda skrzynkowa: klucz (wbudowane) albo komendy GetCase. */
    // ---------- Zar (waluta eventu) ----------
    int zar(UUID id) { return player(id).getInt("zar"); }

    void addZar(UUID id, int n) { player(id).set("zar", Math.max(0, zar(id) + n)); }

    boolean setting(UUID id, String key) { return player(id).getBoolean("ust." + key, true); }

    void toggleSetting(UUID id, String key) { player(id).set("ust." + key, !setting(id, key)); save(); }

    // ---------- Sklep Zaru ----------
    private int nextShopNr() {
        ConfigurationSection sec = data.getConfigurationSection("sklep");
        int max = 0;
        if (sec != null) for (String k : sec.getKeys(false)) { try { max = Math.max(max, Integer.parseInt(k)); } catch (NumberFormatException ignored) { } }
        return max + 1;
    }

    int addShop(ItemStack it, int price, int limit, String chest, int amount) {
        int n = nextShopNr();
        data.set("sklep." + n + ".przedmiot", it);
        data.set("sklep." + n + ".cena", Math.max(1, price));
        data.set("sklep." + n + ".limit", Math.max(0, limit));
        if (chest != null) { data.set("sklep." + n + ".skrzynka", chest); data.set("sklep." + n + ".ilosc", Math.max(1, amount)); }
        save();
        return n;
    }

    /** Numery pozycji sklepu (rosnaco). Przy pierwszym uzyciu wstawia domyslne. */
    List<Integer> shopNrs() {
        if (!data.contains("sklep")) {
            addShop(new ItemStack(Material.GOLDEN_APPLE, 3), 30, 0, null, 0);
            addShop(new ItemStack(Material.EXPERIENCE_BOTTLE, 16), 25, 0, null, 0);
            addShop(new ItemStack(Material.FIREWORK_ROCKET, 32), 20, 0, null, 0);
            addShop(new ItemStack(Material.DIAMOND, 4), 80, 0, null, 0);
            addShop(new ItemStack(Material.TOTEM_OF_UNDYING, 1), 120, 3, null, 0);
            addShop(new ItemStack(Material.NETHERITE_INGOT, 1), 250, 2, null, 0);
            addShop(new ItemStack(Chests.icon("ognia")), 150, 3, "ognia", 1);
            addShop(new ItemStack(Chests.icon("feniksa")), 500, 1, "feniksa", 1);
        }
        List<Integer> out = new ArrayList<>();
        ConfigurationSection sec = data.getConfigurationSection("sklep");
        if (sec != null) for (String k : sec.getKeys(false)) { try { out.add(Integer.parseInt(k)); } catch (NumberFormatException ignored) { } }
        Collections.sort(out);
        return out;
    }

    void buy(Player p, int nr) {
        ConfigurationSection sec = data.getConfigurationSection("sklep." + nr);
        if (sec == null) { msg(p, "<red>Tej pozycji już nie ma."); return; }
        UUID id = p.getUniqueId();
        ConfigurationSection s = player(id);
        int price = sec.getInt("cena"), limit = sec.getInt("limit"), bought = s.getInt("kupione." + nr);
        if (limit > 0 && bought >= limit) { msg(p, "<red>Osiągnąłeś limit zakupu tej pozycji (" + limit + ")."); return; }
        if (zar(id) < price) { msg(p, "<red>Za mało Żaru: masz <white>" + zar(id) + "<red>, potrzeba <white>" + price + "<red>."); return; }
        String ch = sec.getString("skrzynka");
        if ("gwiazdkowa".equals(ch)) { msg(p, "<red>Tej skrzynki nie da się kupić."); return; }
        s.set("zar", zar(id) - price);
        s.set("kupione." + nr, bought + 1);
        if (ch != null && validChest(ch)) chests.give(p, ch, sec.getInt("ilosc", 1));
        else {
            ItemStack it = sec.getItemStack("przedmiot");
            if (it != null) p.getInventory().addItem(it.clone()).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
        save();
        p.playSound(p.getLocation(), "entity.experience_orb.pickup", 1f, 1.2f);
        p.playSound(p.getLocation(), "block.amethyst_block.chime", 1f, 1.5f);
        msg(p, "<green>Zakupiono! <gold>-" + price + " Żaru <gray>(zostało " + zar(id) + ")");
    }

    int gwLimit() { return getConfig().getInt("limit-gwiazdkowa", 3); }

    int gwDone(UUID id) { return player(id).getInt("gw.zdobyte"); }

    void reward(Player p, String id) {
        if ("gwiazdkowa".equals(id)) {
            ConfigurationSection gs = player(p.getUniqueId());
            if (gs.getInt("gw.zdobyte") >= gwLimit()) {
                msg(p, "<red>Masz już maksymalną liczbę Skrzynek Gwiazdkowych w tym evencie (" + gwLimit() + ").");
                return;
            }
            gs.set("gw.zdobyte", gs.getInt("gw.zdobyte") + 1);
        }
        if ("getcase".equalsIgnoreCase(getConfig().getString("skrzynki-tryb", "wbudowane"))) {
            run(p, getConfig().getStringList("getcase." + id));
            msg(p, "Zdobywasz: " + chestName(id));
        } else {
            chests.give(p, id, 1);
            msg(p, "Zdobywasz: " + chestName(id) + " <dark_gray>» <gray>kliknij ją PPM, aby otworzyć.");
        }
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
        String statKey = "stat." + type.name();
        player(id).set(statKey, best ? Math.max(player(id).getInt(statKey), n) : player(id).getInt(statKey) + n);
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

    void complete(Player p, Mission m) {
        UUID id = p.getUniqueId();
        ConfigurationSection s = player(id);
        if (s.getBoolean("zrobione." + m.key())) return;
        s.set("zrobione." + m.key(), true);
        int exp = (int) Math.round(getConfig().getInt(m.easy() ? "exp-latwa" : "exp-trudna") * mult());
        s.set("exp", exp(id) + exp);
        addStars(p, 1);
        int zarGain = getConfig().getInt(m.easy() ? "zar-latwa" : "zar-trudna", m.easy() ? 10 : 25);
        addZar(id, zarGain);
        msg(p, "<green>Ukończono misję <white>" + m.type().text(m.amount()) + "</white>! <yellow>★ "
                + stars(id) + "/" + TOTAL + " <aqua>+" + exp + " EXP <gold>+" + zarGain + " Żaru");
        if (setting(id, "dzwieki")) p.playSound(p.getLocation(), "entity.player.levelup", 1f, 1.4f);
        if (setting(id, "tytuly")) p.showTitle(Title.title(
                text("<gradient:#FF3D00:#FFD600><bold>" + sc("Misja wykonana")),
                text("<yellow>★ " + stars(id) + "/" + TOTAL + " <gold>+" + zarGain + " Żaru")));
        Location l = p.getLocation().add(0, 1, 0);
        p.getWorld().spawnParticle(Particle.FLAME, l, 40, 0.4, 0.6, 0.4, 0.05);
        p.getWorld().spawnParticle(Particle.FIREWORK, l, 30, 0.5, 0.8, 0.5, 0.1);
        boolean wholeDay = missions.values().stream().filter(x -> x.day() == m.day()).allMatch(x -> done(id, x));
        if (wholeDay && !s.getBoolean("odebrane.dzien" + m.day())) {
            s.set("odebrane.dzien" + m.day(), true);
            addZar(id, getConfig().getInt("zar-dzien", 30));
            reward(p, "ognia");
            if (m.day() == day()) {
                s.set("serie.dzien" + m.day(), true);
                final ConfigurationSection ss = s;
                long ok = java.util.stream.IntStream.rangeClosed(1, DAYS).filter(d -> ss.getBoolean("serie.dzien" + d)).count();
                msg(p, "<gold>Seria idealnych dni: <yellow>" + ok + "/" + DAYS + " <gray>(komplet misji w dniu, w którym się pojawiły)");
                if (ok >= DAYS && !s.getBoolean("odebrane.serie")) {
                    s.set("odebrane.serie", true);
                    reward(p, "gwiazdkowa");
                    Bukkit.broadcast(text(getConfig().getString("prefix", "") + "<yellow>" + p.getName()
                            + " <gray>zrobił komplet misji w każdym dniu eventu!"));
                }
            }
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
        boolean bonusChest = level == LEVELS;
        if (items.length == 0 && commands.isEmpty() && !bonusChest) { msg(p, "<gray>Ten poziom nie ma jeszcze nagrody."); return; }
        s.set("karnet." + level, true);
        save();
        for (ItemStack item : items) {
            p.getInventory().addItem(item.clone()).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }
        run(p, commands);
        if (bonusChest && !s.getBoolean("odebrane.karnet10")) {
            s.set("odebrane.karnet10", true);
            reward(p, "gwiazdkowa");
            save();
        }
        p.playSound(p.getLocation(), "entity.experience_orb.pickup", 1f, 1f);
        msg(p, "<green>Odebrano nagrodę za poziom " + level + "!");
    }

    void claimBonus(Player p) {
        ConfigurationSection s = player(p.getUniqueId());
        String today = LocalDate.now(zone()).toString();
        if (today.equals(s.getString("bonus"))) { msg(p, "<gray>Dzisiejszy bonus już odebrany. Wróć jutro!"); return; }
        int exp = getConfig().getInt("bonus-exp", 50);
        s.set("bonus", today);
        s.set("exp", exp(p.getUniqueId()) + exp);
        int zb = getConfig().getInt("zar-bonus", 15);
        addZar(p.getUniqueId(), zb);
        save();
        p.playSound(p.getLocation(), "entity.experience_orb.pickup", 1f, 1f);
        msg(p, "<green>Codzienny bonus: <aqua>+" + exp + " EXP <gold>+" + zb + " Żaru");
    }

    void claimAchievement(Player p, Type t, int tier) {
        List<Integer> th = getConfig().getIntegerList("osiagniecia." + t.name());
        List<String> rewards = getConfig().getStringList("osiagniecia-nagrody");
        UUID id = p.getUniqueId();
        String key = "osiagniecia." + t.name() + "." + tier;
        if (tier >= th.size() || tier >= rewards.size() || stat(id, t) < th.get(tier) || player(id).getBoolean(key)) return;
        player(id).set(key, true);
        reward(p, rewards.get(tier));
        save();
    }

    OfflinePlayer offline(String name) { return Bukkit.getOfflinePlayer(name); }

    Component text(String s) { return MM.deserialize(s); }

    void msg(org.bukkit.command.CommandSender to, String s) {
        to.sendMessage(text(getConfig().getString("prefix", "") + s));
    }
}
