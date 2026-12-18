package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

final class Gui implements Listener {
    /** Sloty poziomow 1-10 w karnecie (27 slotow, wezyk). */
    static final int[] PASS = {0, 2, 4, 6, 8, 26, 24, 22, 20, 18};

    static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, ItemStack> items = new TreeMap<>();
        final Map<Integer, Consumer<ClickType>> clicks = new HashMap<>();
        boolean animate;
        boolean shiftOk;
        IntPredicate editable;
        Consumer<Inventory> onSave;

        @Override
        public Inventory getInventory() { return inv; }

        void set(int slot, ItemStack item) { items.put(slot, item); }

        void set(int slot, ItemStack item, Consumer<ClickType> click) {
            items.put(slot, item);
            clicks.put(slot, click);
        }
    }

    private final Main plugin;

    private static final String G_MAIN = "\uE100", G_MISSIONS = "\uE101", G_PASS = "\uE102", G_CHESTS = "\uE103", G_TOPKA = "\uE104",
            G_ACHV = "\uE105", G_STATS = "\uE106", G_SHOP = "\uE107", G_INFO = "\uE108", G_SET = "\uE109", G_PREV = "\uE10A";

    private boolean textured() { return plugin.getConfig().getBoolean("texturepack.wlacz", false); }

    private String ttl(String glyph, String fallback) { return textured() ? glyphTitle(glyph) : fallback; }

    private String glyphTitle(String glyph) { return "<white><font:og:gui>\uF808" + glyph + "</font>"; }

    private ItemStack tex(ItemStack it, String model) {
        if (!textured()) return it;
        ItemMeta meta = it.getItemMeta();
        meta.setItemModel(new NamespacedKey("og", model));
        it.setItemMeta(meta);
        return it;
    }

    private void skin(Menu m, Map<Integer, String> models) {
        if (!textured()) return;
        models.forEach((slot, model) -> {
            ItemStack it = m.items.get(slot);
            if (it != null) m.items.put(slot, tex(it, model));
        });
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        var c = plugin.getConfig();
        if (textured() && plugin.pack != null) {
            e.getPlayer().setResourcePack(plugin.pack.url, plugin.pack.sha1, c.getBoolean("texturepack.wymagaj", false));
            return;
        }
        String url = c.getString("texturepack.url", "");
        if (!textured() || url.isBlank()) return;
        String sha = c.getString("texturepack.sha1", "");
        if (sha.length() == 40) e.getPlayer().setResourcePack(url, sha, c.getBoolean("texturepack.wymagaj", false));
        else e.getPlayer().setResourcePack(url);
    }

    Gui(Main plugin) { this.plugin = plugin; }

    // ---------- styl ----------
    static String t(String a, String b, String text) {
        return "<gradient:" + a + ":" + b + "><bold>" + Main.sc(text) + "</bold></gradient>";
    }

    private static String b(String s) { return "<dark_gray>≡ <gray>" + s; }

    private static String click(String s) { return "<green>Kliknij <white>▶ <green>" + s; }

    private static String bar(int cur, int max) {
        int c = Math.min(cur, max), f = (int) Math.round(10.0 * c / Math.max(1, max));
        return "<green>" + "▌".repeat(f) + "<dark_gray>" + "▌".repeat(10 - f) + " <white>" + (100 * c / Math.max(1, max)) + "%";
    }

    static Component line(String s) { return Main.MM.deserialize(s).decoration(TextDecoration.ITALIC, false); }

    static ItemStack plain(Material type, String name) {
        ItemStack it = new ItemStack(type);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(line(name));
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack item(Material type, String name, String... lore) {
        ItemStack it = new ItemStack(type);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(line(name));
        meta.lore(Arrays.stream(lore).map(l -> line("<gray>" + l)).toList());
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack glow(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        it.setItemMeta(meta);
        return it;
    }

    Menu menu(int size, String title) {
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, size, Main.MM.deserialize(title));
        return m;
    }

    /** Otwiera menu; przy animate=true ikony pojawiaja sie kolejno (efekt kaskady). */
    private void show(Player p, Menu m) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.openInventory(m.inv);
            p.playSound(p.getLocation(), "ui.button.click", 0.5f, 1.2f);
            if (!m.animate) {
                m.items.forEach(m.inv::setItem);
                return;
            }
            List<Integer> slots = new ArrayList<>(m.items.keySet());
            new BukkitRunnable() {
                int i = 0;

                @Override
                public void run() {
                    if (p.getOpenInventory().getTopInventory() != m.inv) {
                        m.items.forEach(m.inv::setItem);
                        cancel();
                        return;
                    }
                    for (int n = 0; n < 3 && i < slots.size(); n++) {
                        int s = slots.get(i++);
                        m.inv.setItem(s, m.items.get(s));
                    }
                    p.playSound(p.getLocation(), "block.amethyst_block.chime", 0.35f, Math.min(2f, 0.8f + i * 0.03f));
                    if (i >= slots.size()) cancel();
                }
            }.runTaskTimer(plugin, 1L, 1L);
        });
    }

    private void back(Menu m, int slot, Runnable action) {
        m.set(slot, tex(item(Material.ARROW, t("#D7D7D7", "#8F9BB3", "Wróć"), b("Wróć do poprzedniego menu.")), "btn_back"), c -> action.run());
    }

    void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    // ---------- menu glowne ----------
    void main(Player p) {
        UUID id = p.getUniqueId();
        int stars = plugin.stars(id);
        Menu m = menu(54, ttl(G_MAIN, t("#FF3D00", "#FFD600", "Ogniste Gwiazdki")));
        m.animate = true;

        m.set(4, glow(item(Material.NETHER_STAR, t("#FFE259", "#FFA751", "Twój profil"),
                b("Tryb: <white>" + plugin.modeName()),
                b("Gwiazdki: <yellow>" + stars + "/28"), "  " + bar(stars, 28),
                b("EXP: <aqua>" + plugin.exp(id)),
                b("Karnet: <light_purple>" + plugin.level(id) + "/10"),
                b("Żar: <gold>" + plugin.zar(id)),
                b("Skrzynki Gwiazdkowe: <yellow>" + plugin.gwDone(id) + "/" + plugin.gwLimit()))));

        m.set(19, glow(item(Material.MAP, t("#FF6A00", "#FFD000", "Misje dnia"),
                b("Cztery nowe zadania każdego dnia."), b("Nowe za: <white>" + plugin.untilMidnight()),
                "", click("aby zobaczyć misje"))),
                c -> missions(p, Math.max(1, Math.min(7, plugin.day()))));
        m.set(21, glow(item(Material.GOLD_INGOT, t("#FF2E63", "#FFC93C", "Karnet premium"),
                b("Poziom: <white>" + plugin.level(id) + "/10"),
                plugin.premium(p) ? b("<green>Odblokowany") : b("<red>Wymaga Premium"),
                "", click("aby zobaczyć nagrody"))), c -> pass(p));
        m.set(23, item(Material.ENDER_CHEST, t("#FF9A3C", "#FF3C3C", "Skrzynki"),
                b("Zobacz, co może wypaść."), b("Masz: <white>" + plugin.chests.count(p, "ognia") + "<gray>/<white>"
                        + plugin.chests.count(p, "feniksa") + "<gray>/<white>" + plugin.chests.count(p, "gwiazdkowa")),
                "", click("aby zobaczyć nagrody")), c -> chests(p));
        m.set(25, glow(item(Material.BLAZE_POWDER, t("#FFB300", "#FF6A00", "Sklep Żaru"),
                b("Twój Żar: <gold>" + plugin.zar(id)), b("Wymień Żar na nagrody."),
                "", click("aby otworzyć sklep"))), c -> shop(p));

        m.set(37, item(Material.EXPERIENCE_BOTTLE, t("#56F089", "#C6FF4A", "Osiągnięcia"),
                b("Stałe cele za zabójstwa, walki,"), b("obrażenia, czas i koxy."),
                "", click("aby zobaczyć")), c -> achievements(p));
        m.set(39, item(Material.PLAYER_HEAD, t("#FFD700", "#FF8C00", "Topka graczy"),
                b("Najlepsi gracze eventu."), "", click("aby zobaczyć")), c -> topka(p));
        m.set(41, item(Material.CLOCK, t("#4FC3F7", "#B388FF", "Statystyki"),
                b("Twoje wyniki i codzienny bonus."), "", click("aby zobaczyć")), c -> stats(p));
        m.set(43, item(Material.BOOK, t("#FFF3B0", "#FFB300", "Informacje"),
                b("Zasady, nagrody i komendy."), "", click("aby przeczytać")), c -> info(p));
        m.set(45, item(Material.COMPASS, t("#4FC3F7", "#B388FF", "Czas eventu"),
                plugin.active() ? b("Dzień: <white>" + plugin.day() + "/7") : b("<red>Event nie trwa"),
                b("Do końca: <white>" + plugin.timeLeft())));
        m.set(49, item(Material.BARRIER, t("#FF5F5F", "#C40000", "Zamknij")),
                c -> Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory()));
        m.set(53, item(Material.COMPARATOR, t("#D7D7D7", "#8F9BB3", "Ustawienia"),
                b("HUD, tytuły i dźwięki."), "", click("aby zmienić")), c -> settings(p));
        skin(m, Map.ofEntries(Map.entry(4, "btn_star"), Map.entry(19, "btn_missions"), Map.entry(21, "btn_pass"),
                Map.entry(23, "btn_chests"), Map.entry(25, "btn_shop"), Map.entry(37, "btn_osiagniecia"),
                Map.entry(39, "btn_topka"), Map.entry(41, "btn_stats"), Map.entry(43, "btn_info"),
                Map.entry(45, "btn_clock"), Map.entry(49, "btn_close"), Map.entry(53, "btn_settings")));
        show(p, m);
    }

    private List<String> topIds() {
        var section = plugin.data.getConfigurationSection("gracze");
        if (section == null) return List.of();
        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.removeIf(k -> section.getInt(k + ".gwiazdki") <= 0);
        ids.sort(Comparator.comparingInt((String k) -> section.getInt(k + ".gwiazdki"))
                .thenComparingInt(k -> section.getInt(k + ".exp")).reversed());
        return ids.size() > 10 ? ids.subList(0, 10) : ids;
    }

    // ---------- misje: puste GUI, 4 misje na srodku ----------
    void missions(Player p, int day) {
        UUID id = p.getUniqueId();
        int today = plugin.active() ? plugin.day() : 0;
        Menu m = menu(54, ttl(G_MISSIONS, t("#FF6A00", "#FFD000", "Misje dnia " + day)));
        m.animate = true;
        boolean open = day <= today;
        for (Mission x : plugin.missions.values()) {
            if (x.day() != day) continue;
            boolean done = plugin.done(id, x);
            int progress = done ? x.amount() : plugin.progress(id, x);
            ItemStack it = item(open ? x.type().icon : Material.GRAY_DYE,
                    (done ? "<green><bold>" : "<gold><bold>") + x.type().title,
                    b("<white>" + x.type().text(x.amount())), "",
                    b("Postęp: <yellow>" + progress + "/" + x.amount()), "  " + bar(progress, x.amount()), "",
                    b("Nagroda: <yellow>★ 1 <aqua>+" + plugin.getConfig().getInt(x.easy() ? "exp-latwa" : "exp-trudna") + " EXP"),
                    done ? "<green>✔ Wykonane" : open ? "<gold>W trakcie" : "<red>Zablokowane");
            m.set(19 + x.index() * 2, done ? glow(it) : it);
        }
        if (day > 1) m.set(45, tex(item(Material.ARROW, t("#D7D7D7", "#8F9BB3", "Dzień " + (day - 1)), "", click("poprzedni dzień")), "btn_prev"),
                c -> missions(p, day - 1));
        if (day < 7) m.set(53, tex(item(Material.ARROW, t("#D7D7D7", "#8F9BB3", "Dzień " + (day + 1)), "", click("następny dzień")), "btn_next"),
                c -> missions(p, day + 1));
        back(m, 49, () -> main(p));
        show(p, m);
    }

    // ---------- skrzynki (tylko podglad nagrod) ----------
    void chests(Player p) {
        Menu m = menu(27, ttl(G_CHESTS, t("#FF9A3C", "#FF3C3C", "Skrzynki")));
        m.animate = true;
        int[] slots = {11, 13, 15};
        String[] need = {"4 misje z jednego dnia", "14 gwiazdek", "28 gwiazdek"};
        for (int i = 0; i < 3; i++) {
            String cid = Main.CHESTS[i];
            List<String> lines = new ArrayList<>();
            if (i == 2) {
                lines.add(b("Zdobywasz ją na <white>3 sposoby <gray>(max <white>" + plugin.gwLimit() + "<gray>):"));
                lines.add("<dark_gray>  • <white>28 gwiazdek");
                lines.add("<dark_gray>  • <white>komplet misji w każdym z 7 dni");
                lines.add("<dark_gray>  • <white>10. poziom karnetu <gold>(Premium)");
                lines.add(b("Twoje: <yellow>" + plugin.gwDone(p.getUniqueId()) + "/" + plugin.gwLimit()));
            } else {
                lines.add(b("Zdobywasz za: <white>" + need[i]));
            }
            lines.add(b("Dostajesz ją jako przedmiot."));
            lines.add(b("Otwierasz PPM z skrzynką w ręce."));
            lines.add("");
            lines.add(click("aby zobaczyć nagrody"));
            ItemStack it = plugin.chests.skin(item(Chests.icon(cid), Main.chestName(cid), lines.toArray(new String[0])), cid);
            m.set(slots[i], i == 2 ? glow(it) : it, c -> preview(p, cid, () -> chests(p)));
        }
        back(m, 22, () -> main(p));
        show(p, m);
    }

    // ---------- topka ----------
    void topka(Player p) {
        Menu m = menu(54, ttl(G_TOPKA, t("#FFD700", "#FF8C00", "Topka graczy")));
        m.animate = true;
        int[] slots = {13, 21, 23, 28, 29, 30, 31, 32, 33, 34};
        List<String> ids = topIds();
        var section = plugin.data.getConfigurationSection("gracze");
        for (int i = 0; i < ids.size(); i++) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(UUID.fromString(ids.get(i)));
            ItemStack it = item(Material.PLAYER_HEAD, (i == 0 ? "<gold><bold>" : i < 3 ? "<yellow><bold>" : "<white>") + "#" + (i + 1) + " " + op.getName(),
                    b("Gwiazdki: <yellow>" + section.getInt(ids.get(i) + ".gwiazdki") + "/28"),
                    b("EXP: <aqua>" + section.getInt(ids.get(i) + ".exp")));
            SkullMeta sm = (SkullMeta) it.getItemMeta();
            sm.setOwningPlayer(op);
            it.setItemMeta(sm);
            m.set(slots[i], i == 0 ? glow(it) : it);
        }
        if (ids.isEmpty()) m.set(22, item(Material.BARRIER, "<red>Brak graczy", b("Nikt jeszcze nie zdobył gwiazdki.")));
        back(m, 49, () -> main(p));
        show(p, m);
    }

    // ---------- osiagniecia (na zawsze) ----------
    private static final Type[] ACH = {Type.ZABOJSTWA, Type.WALKI, Type.OBRAZENIA, Type.CZAS, Type.KOXY};

    void achievements(Player p) {
        UUID id = p.getUniqueId();
        List<String> rewards = plugin.getConfig().getStringList("osiagniecia-nagrody");
        Menu m = menu(54, ttl(G_ACHV, t("#56F089", "#C6FF4A", "Osiągnięcia")));
        m.animate = true;
        for (int r = 0; r < ACH.length; r++) {
            Type type = ACH[r];
            List<Integer> th = plugin.getConfig().getIntegerList("osiagniecia." + type.name());
            int have = plugin.stat(id, type);
            m.set(r * 9 + 1, item(type.icon, "<gold><bold>" + type.title, b(type.text(have).replace(have + "", "<white>" + have + "<gray>")),
                    b("Łącznie, na zawsze.")));
            for (int tier = 0; tier < Math.min(3, th.size()); tier++) {
                int tt = tier, need = th.get(tier);
                boolean claimed = plugin.player(id).getBoolean("osiagniecia." + type.name() + "." + tier);
                boolean ready = !claimed && have >= need;
                String reward = tier < rewards.size() ? rewards.get(tier) : "ognia";
                ItemStack it = item(claimed ? Material.LIME_DYE : ready ? Material.GOLD_INGOT : Material.GRAY_DYE,
                        (claimed ? "<green>" : ready ? "<yellow><bold>" : "<gray>") + "Poziom " + (tier + 1),
                        b("Wymóg: <white>" + need), "  " + bar(have, need), b("Nagroda: " + Main.chestName(reward)), "",
                        claimed ? "<green>✔ Odebrane" : ready ? click("aby odebrać") : "<red>Jeszcze nie");
                m.set(r * 9 + 3 + tier * 2, ready ? glow(it) : it, c -> { plugin.claimAchievement(p, type, tt); achievements(p); });
            }
        }
        back(m, 49, () -> main(p));
        show(p, m);
    }

    // ---------- statystyki + codzienny bonus ----------
    void stats(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(27, ttl(G_STATS, t("#4FC3F7", "#B388FF", "Statystyki")));
        m.animate = true;
        Type[] list = {Type.ZABOJSTWA, Type.WALKI, Type.OBRAZENIA, Type.TRAFIENIA, Type.STRZALY, Type.KOXY, Type.SERIA};
        for (int i = 0; i < list.length; i++) {
            int v = plugin.stat(id, list[i]);
            m.set(10 + i, item(list[i].icon, "<gold><bold>" + list[i].title, b("Razem: <white>" + v)));
        }
        int min = plugin.stat(id, Type.CZAS);
        m.set(4, item(Material.CLOCK, "<aqua><bold>Czas gry", b("W evencie: <white>" + (min / 60) + "h " + (min % 60) + "min")));
        boolean got = LocalDate.now(plugin.zone()).toString().equals(plugin.player(id).getString("bonus"));
        m.set(22, glow(item(got ? Material.MINECART : Material.CHEST_MINECART, t("#56F089", "#C6FF4A", "Codzienny bonus"),
                b("+" + plugin.getConfig().getInt("bonus-exp", 50) + " EXP do karnetu"), b("+" + plugin.getConfig().getInt("zar-bonus", 15) + " Żaru"), "",
                got ? "<green>✔ Dzisiaj odebrany" : click("aby odebrać"))), c -> { plugin.claimBonus(p); stats(p); });
        skin(m, Map.of(22, "btn_bonus"));
        back(m, 18, () -> main(p));
        show(p, m);
    }

    /** Podglad zawartosci skrzynki z szansami. back=null -> bez przycisku wroc. */
    void preview(Player p, String cid, Runnable backAction) {
        List<ItemStack> loot = plugin.chests.loot(cid);
        int total = Math.max(1, plugin.chests.totalWeight(loot));
        Menu m = menu(54, ttl(G_PREV, Main.chestName(cid)));
        p.sendActionBar(Main.MM.deserialize(Main.chestName(cid)));
        m.animate = true;
        for (int i = 0; i < Math.min(45, loot.size()); i++) {
            ItemStack orig = loot.get(i), it = plugin.chests.clean(orig);
            ItemMeta meta = it.getItemMeta();
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(line(b("Szansa: <yellow>" + String.format(Locale.US, "%.1f", 100.0 * plugin.chests.weight(orig) / total) + "%")));
            if (p.hasPermission("gwiazdki.admin")) lore.add(line(b("Waga: <white>" + plugin.chests.weight(orig))));
            meta.lore(lore);
            it.setItemMeta(meta);
            m.set(i, it);
        }
        if (loot.isEmpty()) m.set(22, item(Material.BARRIER, "<red>Brak nagród", b("Admin musi ustawić nagrody.")));
        if (backAction != null) back(m, 49, backAction);
        else m.set(49, item(Material.BARRIER, t("#FF5F5F", "#C40000", "Zamknij")),
                c -> Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory()));
        show(p, m);
    }

    // ---------- karnet ----------
    private void pass(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(27, ttl(G_PASS, t("#FF2E63", "#FFC93C", "Karnet premium")));
        m.animate = true;
        if (!textured()) {
            for (int s : new int[]{1, 3, 5, 7}) m.set(s, plain(Material.GOLD_NUGGET, "<gold>»"));
            for (int s : new int[]{19, 21, 23, 25}) m.set(s, plain(Material.GOLD_NUGGET, "<gold>«"));
            m.set(17, plain(Material.GOLD_NUGGET, "<gold>▼"));
        }
        for (int i = 0; i < 10; i++) {
            int level = i + 1;
            ItemStack[] rewards = plugin.passItems(level);
            boolean claimed = plugin.player(id).getBoolean("karnet." + level);
            boolean ready = plugin.premium(p) && plugin.level(id) >= level && !claimed;
            ItemStack icon = rewards.length > 0 ? rewards[0].clone() : new ItemStack(Material.CHEST_MINECART);
            ItemMeta meta = icon.getItemMeta();
            meta.displayName(line(t("#FF2E63", "#FFC93C", "Poziom " + level)));
            List<Component> lore = new ArrayList<>();
            for (ItemStack r : rewards) {
                lore.add(line(b(r.getAmount() + "x ")).append(Component.translatable(r.translationKey())));
            }
            if (!plugin.passCommands(level).isEmpty()) lore.add(line(b("Nagroda specjalna")));
            lore.add(Component.empty());
            lore.add(line(claimed ? "<green>✔ Odebrane" : !plugin.premium(p) ? "<red>Wymaga karnetu Premium"
                    : ready ? click("aby odebrać!") : "<red>Zdobądź więcej EXP"));
            meta.lore(lore);
            icon.setItemMeta(meta);
            m.set(PASS[i], ready ? glow(icon) : icon, c -> { plugin.claim(p, level); pass(p); });
        }
        m.set(13, item(Material.EXPERIENCE_BOTTLE, t("#4FC3F7", "#B388FF", "Poziom " + plugin.level(id) + " z 10"),
                b("EXP: <white>" + plugin.exp(id)), "  " + bar(plugin.exp(id), plugin.getConfig().getInt("exp-na-poziom", 350) * 10)));
        back(m, 9, () -> main(p));
        show(p, m);
    }

    // ---------- sklep zaru ----------
    void shop(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(54, ttl(G_SHOP, t("#FFB300", "#FF6A00", "Sklep Żaru")));
        m.animate = true;
        m.set(4, glow(tex(item(Material.BLAZE_POWDER, t("#FFB300", "#FF6A00", "Twój Żar: " + plugin.zar(id)),
                b("Misja łatwa: <gold>+" + plugin.getConfig().getInt("zar-latwa", 10)),
                b("Misja trudna: <gold>+" + plugin.getConfig().getInt("zar-trudna", 25)),
                b("Komplet dnia: <gold>+" + plugin.getConfig().getInt("zar-dzien", 30)),
                b("Codzienny bonus: <gold>+" + plugin.getConfig().getInt("zar-bonus", 15))), "btn_zar")));
        int[] slots = new int[21];
        for (int i = 0; i < 21; i++) slots[i] = 10 + (i / 7) * 9 + (i % 7);
        List<Integer> nrs = plugin.shopNrs();
        for (int i = 0; i < Math.min(21, nrs.size()); i++) {
            final int nr = nrs.get(i);
            ConfigurationSection sec = plugin.data.getConfigurationSection("sklep." + nr);
            if (sec == null) continue;
            String ch = sec.getString("skrzynka");
            ItemStack disp;
            if (ch != null && Main.validChest(ch)) {
                disp = plugin.chests.skin(new ItemStack(Chests.icon(ch), sec.getInt("ilosc", 1)), ch);
            } else {
                ItemStack base = sec.getItemStack("przedmiot");
                disp = base == null ? new ItemStack(Material.BARRIER) : base.clone();
            }
            int price = sec.getInt("cena"), limit = sec.getInt("limit"), bought = plugin.player(id).getInt("kupione." + nr);
            boolean maxed = limit > 0 && bought >= limit, afford = plugin.zar(id) >= price;
            ItemMeta meta = disp.getItemMeta();
            if (ch != null && Main.validChest(ch)) meta.displayName(line(Main.chestName(ch)));
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(line(b("Cena: <gold>" + price + " Żaru")));
            if (limit > 0) lore.add(line(b("Kupione: <white>" + bought + "/" + limit)));
            lore.add(Component.empty());
            lore.add(line(maxed ? "<red>✘ Limit osiągnięty" : !afford ? "<red>✘ Za mało Żaru" : click("aby kupić")));
            meta.lore(lore);
            disp.setItemMeta(meta);
            m.set(slots[i], (afford && !maxed) ? glow(disp) : disp, c -> { plugin.buy(p, nr); shop(p); });
        }
        if (nrs.isEmpty()) m.set(22, item(Material.BARRIER, "<red>Sklep jest pusty", b("Admin dodaje przedmioty komendą"),
                b("<white>/gwiazdki admin sklep dodaj <cena>")));
        back(m, 49, () -> main(p));
        show(p, m);
    }

    // ---------- informacje ----------
    void info(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(54, ttl(G_INFO, t("#FFF3B0", "#FFB300", "Informacje")));
        m.animate = true;
        m.set(11, item(Material.BOOK, t("#FFF3B0", "#FFB300", "Jak to działa"),
                b("Event trwa <white>7 dni <gray>i wraca co miesiąc."), b("Codziennie <white>4 misje<gray>, takie same dla wszystkich."),
                b("Nowe misje o północy."), b("Zaległe możesz nadrobić w menu misji.")));
        m.set(13, item(Material.MAP, t("#FF6A00", "#FFD000", "Misje i gwiazdki"),
                b("Misja = <yellow>1 gwiazdka <gray>+ <aqua>EXP <gray>+ <gold>Żar<gray>."), b("Łatwa: <aqua>" + plugin.getConfig().getInt("exp-latwa")
                        + " EXP<gray>, trudna: <aqua>" + plugin.getConfig().getInt("exp-trudna") + " EXP"),
                b("Razem do zdobycia: <yellow>28 gwiazdek<gray>.")));
        m.set(15, item(Material.ENDER_CHEST, t("#FF9A3C", "#FF3C3C", "Skrzynki"),
                b("<gold>Skrzynka Ognia <gray>- 4 misje z dnia"), b("<light_purple>Skrzynka Feniksa <gray>- 14 gwiazdek"),
                b("<yellow>Skrzynka Gwiazdkowa <gray>- patrz niżej"), b("Otwierasz PPM z skrzynką w ręce.")));
        m.set(20, item(Material.GOLD_INGOT, t("#FF2E63", "#FFC93C", "Karnet i EXP"),
                b("10 poziomów po <white>" + plugin.getConfig().getInt("exp-na-poziom", 350) + " EXP<gray>."),
                b("Nagrody tylko dla <light_purple>Premium<gray>."), b("Codzienny bonus: <aqua>+" + plugin.getConfig().getInt("bonus-exp", 50) + " EXP")));
        m.set(22, item(Material.BLAZE_POWDER, t("#FFB300", "#FF6A00", "Żar i sklep"),
                b("Żar zdobywasz za misje i bonusy."), b("Wydajesz go w <white>Sklepie Żaru<gray>."), b("Twój Żar: <gold>" + plugin.zar(id))));
        m.set(24, item(Material.EXPERIENCE_BOTTLE, t("#56F089", "#C6FF4A", "Osiągnięcia"),
                b("Stałe cele na zawsze."), b("Za poziomy dostajesz skrzynki.")));
        m.set(29, item(Material.COMMAND_BLOCK, t("#4FC3F7", "#B388FF", "Komendy"),
                b("<white>/gwiazdki <gray>- menu"), b("<white>/gwiazdki misje [dzień]"), b("<white>/gwiazdki sklep"),
                b("<white>/gwiazdki topka<gray>, <white>statystyki<gray>, <white>bonus"), b("<white>/gwiazdki ustawienia<gray>, <white>hud")));
        m.set(31, glow(item(Material.NETHER_STAR, t("#FFE259", "#FFA751", "Skrzynka Gwiazdkowa"),
                b("Maksymalnie <white>" + plugin.gwLimit() + " <gray>na event:"), "<dark_gray>  • <white>28 gwiazdek",
                "<dark_gray>  • <white>komplet misji w każdym z 7 dni", "<dark_gray>  • <white>10. poziom karnetu <gold>(Premium)",
                b("Twoje: <yellow>" + plugin.gwDone(id) + "/" + plugin.gwLimit()))));
        m.set(33, item(Material.CLOCK, t("#4FC3F7", "#B388FF", "Czas eventu"),
                plugin.active() ? b("Dzień: <white>" + plugin.day() + "/7") : b("<red>Event nie trwa"),
                b("Tryb: <white>" + plugin.modeName()), b("Do końca: <white>" + plugin.timeLeft())));
        skin(m, Map.of(11, "btn_rules", 13, "btn_missions", 15, "btn_chests", 20, "btn_pass", 22, "btn_zar",
                24, "btn_osiagniecia", 29, "btn_info", 31, "btn_star", 33, "btn_clock"));
        back(m, 49, () -> main(p));
        show(p, m);
    }

    // ---------- ustawienia ----------
    void settings(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(27, ttl(G_SET, t("#D7D7D7", "#8F9BB3", "Ustawienia")));
        m.animate = true;
        boolean hud = !plugin.data.getBoolean("ukryte." + id);
        m.set(11, item(hud ? Material.LIME_DYE : Material.GRAY_DYE, t("#4FC3F7", "#B388FF", "Misje na scoreboardzie"),
                b("Status: " + (hud ? "<green>włączone" : "<red>wyłączone")), "", click("aby przełączyć")), c -> {
            plugin.data.set("ukryte." + id, hud);
            plugin.save();
            settings(p);
        });
        boolean tit = plugin.setting(id, "tytuly");
        m.set(13, item(tit ? Material.LIME_DYE : Material.GRAY_DYE, t("#FFD700", "#FF8C00", "Tytuły po misji"),
                b("Status: " + (tit ? "<green>włączone" : "<red>wyłączone")), "", click("aby przełączyć")), c -> {
            plugin.toggleSetting(id, "tytuly");
            settings(p);
        });
        boolean snd = plugin.setting(id, "dzwieki");
        m.set(15, item(snd ? Material.LIME_DYE : Material.GRAY_DYE, t("#56F089", "#C6FF4A", "Dźwięki eventu"),
                b("Status: " + (snd ? "<green>włączone" : "<red>wyłączone")), "", click("aby przełączyć")), c -> {
            plugin.toggleSetting(id, "dzwieki");
            settings(p);
        });
        back(m, 22, () -> main(p));
        show(p, m);
    }

    // ---------- panel admina ----------
    void admin(Player p) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, t("#FF5F5F", "#C40000", "Panel administratora"));
        m.animate = true;
        m.set(4, item(Material.CLOCK, t("#FFD600", "#FF8C00", "Status"),
                plugin.active() ? b("<green>Trwa, dzień " + plugin.day() + "/7") : b("<red>Nie trwa"),
                b("Tryb: <white>" + plugin.modeName()), b("Do końca: <white>" + plugin.timeLeft())));
        m.set(20, item(Material.LIME_CONCRETE, "<green><bold>" + Main.sc("Start eventu"),
                b("SHIFT + klik"), b("<red>Czyści postęp graczy<gray>, klucze zostają.")),
                c -> { if (c.isShiftClick() && !plugin.active()) { plugin.start(); admin(p); } });
        m.set(22, item(Material.RED_CONCRETE, "<red><bold>" + Main.sc("Stop eventu"), b("SHIFT + klik")),
                c -> { if (c.isShiftClick()) { plugin.stop(); admin(p); } });
        m.set(24, item(Material.COMPARATOR, "<aqua><bold>" + Main.sc("Przeładuj config")),
                c -> { plugin.reload(); plugin.msg(p, "<green>Przeładowano."); });
        m.set(29, item(Material.COMPASS, "<gold><bold>" + Main.sc("Tryb: " + plugin.modeName()),
                b("Przełącz Anarchia / SkyPvP"), b("Tylko gdy event nie trwa")), c -> {
            if (plugin.active()) { plugin.msg(p, "<red>Najpierw zatrzymaj event."); return; }
            plugin.setMode(plugin.mode().equals("skypvp") ? "anarchia" : "skypvp");
            admin(p);
        });
        m.set(31, item(Material.WRITABLE_BOOK, "<gold><bold>" + Main.sc("Edytor misji"), b("Zmieniaj ilości w misjach")), c -> editMissions(p));
        m.set(33, item(Material.GOLD_BLOCK, "<gold><bold>" + Main.sc("Edytor karnetu"), b("Wkładaj itemy na poziomy")), c -> editPass(p));
        m.set(38, item(Material.ENDER_CHEST, "<gold><bold>" + Main.sc("Nagrody skrzynek"),
                b("Lewy: edytuj nagrody"), b("Prawy: podgląd z szansami")), c -> chestAdmin(p));
        m.set(40, item(Material.PLAYER_HEAD, "<gold><bold>" + Main.sc("Gracze"), b("Gwiazdki, EXP, Premium, klucze")), c -> players(p));
        m.set(42, item(Material.GOAT_HORN, "<gold><bold>" + Main.sc("Ogłoś event"), b("Wiadomość i dźwięk dla wszystkich")),
                c -> Bukkit.dispatchCommand(p, "gwiazdki admin ogloszenie"));
        m.set(49, item(Material.ARROW, t("#D7D7D7", "#8F9BB3", "Wróć")), c -> main(p));
        show(p, m);
    }

    private void chestAdmin(Player p) {
        Menu m = menu(27, t("#FF9A3C", "#FF3C3C", "Nagrody skrzynek"));
        int[] slots = {11, 13, 15};
        Material[] icons = {Material.CHEST, Material.ENDER_CHEST, Material.RED_SHULKER_BOX};
        for (int i = 0; i < 3; i++) {
            String cid = Main.CHESTS[i];
            m.set(slots[i], plugin.chests.skin(item(icons[i], Main.chestName(cid), b("Przedmiotów: <white>" + plugin.chests.loot(cid).size()), "",
                    click("aby edytować <dark_gray>(lewy)"), click("aby zobaczyć <dark_gray>(prawy)")), cid), c -> {
                if (c.isRightClick()) preview(p, cid, () -> chestAdmin(p));
                else editLoot(p, cid);
            });
        }
        back(m, 22, () -> admin(p));
        show(p, m);
    }

    void editLoot(Player p, String cid) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<gold><bold>" + Main.sc("Nagrody: " + cid));
        m.editable = s -> true;
        m.shiftOk = true;
        List<ItemStack> loot = plugin.chests.loot(cid);
        for (int i = 0; i < Math.min(54, loot.size()); i++) m.set(i, loot.get(i).clone());
        m.onSave = inv -> {
            List<ItemStack> out = new ArrayList<>();
            for (ItemStack it : inv.getContents()) if (it != null && !it.getType().isAir()) out.add(it.clone());
            plugin.data.set("loot." + cid, out);
            plugin.save();
            plugin.msg(p, "<green>Zapisano " + out.size() + " nagród. <gray>Wagę ustawisz: /gwiazdki admin skrzynka waga <n>");
        };
        show(p, m);
    }

    private void editMissions(Player p) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<gold><bold>" + Main.sc("Edytor misji: kolumna = dzień"));
        for (Mission x : plugin.missions.values()) {
            m.set((x.index() + 1) * 9 + x.day(), item(x.type().icon, "<gold>Dzień " + x.day() + ": " + x.type().title,
                    b("<white>" + x.type().text(x.amount())), "", b("Lewy: +1  Prawy: -1"), b("SHIFT: po 10")), c -> {
                int step = (c.isShiftClick() ? 10 : 1) * (c.isRightClick() ? -1 : 1);
                String path = "misje." + plugin.mode() + "." + x.day();
                List<String> list = new ArrayList<>(plugin.getConfig().getStringList(path));
                list.set(x.index(), x.type() + ":" + Math.max(1, x.amount() + step) + ":" + (x.easy() ? "latwa" : "trudna"));
                plugin.getConfig().set(path, list);
                plugin.saveConfig();
                plugin.loadMissions();
                editMissions(p);
            });
        }
        back(m, 49, () -> admin(p));
        show(p, m);
    }

    private void editPass(Player p) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(27, "<gold><bold>" + Main.sc("Edytor karnetu: poziomy 1-10"));
        Set<Integer> allowed = new HashSet<>();
        for (int s : PASS) allowed.add(s);
        m.editable = allowed::contains;
        for (int i = 0; i < 10; i++) {
            ItemStack[] items = plugin.passItems(i + 1);
            if (items.length > 0) m.set(PASS[i], items[0].clone());
        }
        m.set(13, item(Material.PAPER, "<yellow>Jak edytować?", b("Wkładaj itemy w sloty poziomów."), b("Zamknięcie = zapis."),
                b("Komendy: /gwiazdki admin karnet komenda <poziom> <komenda>")));
        m.onSave = inv -> {
            for (int i = 0; i < 10; i++) {
                ItemStack it = inv.getItem(PASS[i]);
                plugin.data.set("karnet.itemy." + (i + 1), it == null ? null : new ArrayList<>(List.of(it.clone())));
            }
            plugin.save();
            plugin.msg(p, "<green>Zapisano nagrody karnetu.");
        };
        show(p, m);
    }

    private void players(Player admin) {
        if (!admin.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<gold><bold>" + Main.sc("Gracze online"));
        int slot = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            m.set(slot++, head(target, click("aby zarządzać")), c -> manage(admin, target));
        }
        back(m, 49, () -> admin(admin));
        show(admin, m);
    }

    private ItemStack head(Player target, String... lore) {
        ItemStack it = item(Material.PLAYER_HEAD, "<yellow>" + target.getName(), lore);
        SkullMeta meta = (SkullMeta) it.getItemMeta();
        meta.setOwningPlayer((OfflinePlayer) target);
        it.setItemMeta(meta);
        return it;
    }

    private void manage(Player admin, Player target) {
        if (!admin.hasPermission("gwiazdki.admin") || !target.isOnline()) return;
        UUID id = target.getUniqueId();
        Menu m = menu(27, "<gold><bold>" + Main.sc("Gracz: " + target.getName()));
        m.set(4, head(target, b("Gwiazdki: " + plugin.stars(id)), b("EXP: " + plugin.exp(id)), b("Premium: " + plugin.premium(target))));
        m.set(10, item(Material.NETHER_STAR, "<yellow>Gwiazdki", b("Lewy: +1  Prawy: -1")), c -> {
            plugin.addStars(target, c.isRightClick() ? -1 : 1);
            manage(admin, target);
        });
        m.set(12, item(Material.EXPERIENCE_BOTTLE, "<aqua>EXP", b("Lewy: +100  Prawy: -100")), c -> {
            plugin.player(id).set("exp", Math.max(0, plugin.exp(id) + (c.isRightClick() ? -100 : 100)));
            manage(admin, target);
        });
        m.set(14, item(Material.GOLD_INGOT, "<gold>Premium", b("Włącz / wyłącz")), c -> {
            plugin.player(id).set("premium", !plugin.player(id).getBoolean("premium"));
            manage(admin, target);
        });
        m.set(16, item(Material.TNT, "<red>Reset postępu", b("SHIFT + klik")), c -> {
            if (!c.isShiftClick()) return;
            for (String k : new String[]{"postep", "zrobione", "gwiazdki", "exp", "odebrane", "karnet"}) plugin.player(id).set(k, null);
            manage(admin, target);
        });
        int[] cs = {19, 21, 23};
        for (int i = 0; i < 3; i++) {
            String cid = Main.CHESTS[i];
            m.set(cs[i], plugin.chests.skin(item(Chests.icon(cid), Main.chestName(cid), b("W ekwipunku: <yellow>" + plugin.chests.count(target, cid)),
                    b("Lewy: daj 1  Prawy: zabierz 1")), cid), c -> {
                if (c.isRightClick()) plugin.chests.take(target, cid, 1);
                else plugin.chests.give(target, cid, 1);
                manage(admin, target);
            });
        }
        back(m, 22, () -> players(admin));
        show(admin, m);
    }

    // ---------- klikniecia ----------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        int slot = e.getRawSlot();
        if (m.editable != null) {
            if (e.getClick() == ClickType.DOUBLE_CLICK) { e.setCancelled(true); return; }
            if (slot < m.inv.getSize()) {
                if (!m.editable.test(slot)) e.setCancelled(true);
            } else if (e.isShiftClick() && !m.shiftOk) {
                e.setCancelled(true);
            }
            return;
        }
        e.setCancelled(true);
        if (slot < 0 || slot >= m.inv.getSize() || m.inv.getItem(slot) == null) return;
        Consumer<ClickType> action = m.clicks.get(slot);
        if (action != null) action.accept(e.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder() instanceof Menu m && m.onSave != null) m.onSave.accept(m.inv);
    }
}
