package pl.firestar.gwiazdki;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.function.Consumer;

final class Gui implements Listener {
    /** Sloty poziomow 1-10 w karnecie (27 slotow, wezyk). */
    private static final int[] PASS = {0, 2, 4, 6, 8, 26, 24, 22, 20, 18};

    private static final class Menu implements InventoryHolder {
        Inventory inv;
        final Map<Integer, Consumer<ClickType>> clicks = new HashMap<>();
        boolean editor;

        @Override
        public Inventory getInventory() { return inv; }

        void set(int slot, ItemStack item) { inv.setItem(slot, item); }

        void set(int slot, ItemStack item, Consumer<ClickType> click) {
            inv.setItem(slot, item);
            clicks.put(slot, click);
        }
    }

    private final Main plugin;

    Gui(Main plugin) { this.plugin = plugin; }

    // ---------- pomocnicze ----------
    private Menu menu(int size, String title) {
        Menu m = new Menu();
        m.inv = Bukkit.createInventory(m, size, plugin.text(title));
        return m;
    }

    private Component line(String s) {
        return plugin.text(s).decoration(TextDecoration.ITALIC, false);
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

    /** Ognista ramka + czarne tlo. */
    private void frame(Menu m) {
        int size = m.inv.getSize();
        for (int i = 0; i < size; i++) {
            boolean edge = i < 9 || i >= size - 9 || i % 9 == 0 || i % 9 == 8;
            Material type = !edge ? Material.BLACK_STAINED_GLASS_PANE
                    : i % 2 == 0 ? Material.ORANGE_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE;
            m.set(i, item(type, " "));
        }
    }

    private void show(Player p, Menu m) {
        Bukkit.getScheduler().runTask(plugin, () -> p.openInventory(m.inv));
        p.playSound(p.getLocation(), "ui.button.click", 0.5f, 1.2f);
    }

    private void back(Menu m, int slot, Runnable action) {
        m.set(slot, item(Material.ARROW, "<gradient:#D7D7D7:#8F9BB3><bold>Wróć</bold></gradient>"), c -> action.run());
    }

    void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    // ---------- menu glowne ----------
    void main(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(54, "<gradient:#FF3D00:#FFD600><bold>OGNISTE GWIAZDKI</bold></gradient>");
        frame(m);
        m.set(4, item(Material.BOOK, "<gradient:#FFF3B0:#FFB300><bold>Zasady</bold></gradient>",
                "Event trwa 7 dni.", "Codziennie 4 nowe misje.", "1 misja = 1 gwiazdka + EXP.",
                "Zaległe misje można nadrobić."));
        m.set(20, glow(item(Material.MAP, "<gradient:#FF6A00:#FFD000><bold>Misje Dnia</bold></gradient>",
                "Zobacz dzisiejsze zadania.", "", "<yellow>Kliknij!")),
                c -> missions(p, Math.max(1, Math.min(7, plugin.day()))));
        m.set(22, item(Material.NETHER_STAR, "<gradient:#FFE259:#FFA751><bold>Twoje Gwiazdki</bold></gradient>",
                "Gwiazdki: <yellow>" + plugin.stars(id) + "/28", "EXP: <aqua>" + plugin.exp(id),
                "Poziom karnetu: <light_purple>" + plugin.level(id) + "/10"));
        m.set(24, item(Material.ENDER_CHEST, "<gradient:#FF9A3C:#FF3C3C><bold>Skrzynki</bold></gradient>",
                "Zobacz, za co są skrzynki.", "", "<yellow>Kliknij!"), c -> chests(p));
        m.set(31, glow(item(Material.GOLD_INGOT, "<gradient:#FF2E63:#FFC93C><bold>Karnet Premium</bold></gradient>",
                "Poziom: <white>" + plugin.level(id) + "/10", plugin.premium(p) ? "<green>Odblokowany" : "<red>Zablokowany",
                "", "<yellow>Kliknij!")), c -> pass(p));
        m.set(38, item(Material.CLOCK, "<gradient:#4FC3F7:#B388FF><bold>Czas Eventu</bold></gradient>",
                plugin.active() ? "Dzień: <white>" + plugin.day() + "/7" : "Event nie trwa", "Do końca: <white>" + plugin.timeLeft()));
        m.set(40, item(Material.DIAMOND, "<gradient:#56F089:#C6FF4A><bold>Nagrody</bold></gradient>",
                "4 misje z dnia: <gold>Skrzynka Ognia", "14 gwiazdek: <light_purple>Skrzynka Feniksa",
                "28 gwiazdek: <yellow>Skrzynka Gwiazdkowa", "Karnet: 10 poziomów nagród"));
        m.set(42, item(Material.PLAYER_HEAD, "<gradient:#FFD700:#FF8C00><bold>Topka Graczy</bold></gradient>", top()));
        m.set(49, item(Material.BARRIER, "<gradient:#FF5F5F:#C40000><bold>Zamknij</bold></gradient>"),
                c -> Bukkit.getScheduler().runTask(plugin, () -> p.closeInventory()));
        show(p, m);
    }

    private String[] top() {
        var section = plugin.data.getConfigurationSection("gracze");
        if (section == null) return new String[]{"Brak graczy"};
        List<String> ids = new ArrayList<>(section.getKeys(false));
        ids.sort(Comparator.comparingInt((String k) -> section.getInt(k + ".gwiazdki"))
                .thenComparingInt(k -> section.getInt(k + ".exp")).reversed());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(10, ids.size()); i++) {
            String name = Bukkit.getOfflinePlayer(UUID.fromString(ids.get(i))).getName();
            out.add("<gold>" + (i + 1) + ". <white>" + name + " <yellow>★ " + section.getInt(ids.get(i) + ".gwiazdki"));
        }
        return out.isEmpty() ? new String[]{"Brak graczy"} : out.toArray(String[]::new);
    }

    void missions(Player p, int day) {
        UUID id = p.getUniqueId();
        int today = plugin.active() ? plugin.day() : 0;
        Menu m = menu(54, "<gradient:#FF6A00:#FFD000><bold>Misje Dnia " + day + "</bold></gradient>");
        frame(m);
        for (int d = 1; d <= 7; d++) {
            int target = d;
            boolean open = d <= today;
            ItemStack it = item(open ? Material.YELLOW_DYE : Material.GRAY_DYE, (open ? "<yellow>" : "<gray>") + "Dzień " + d,
                    open ? "Kliknij, aby zobaczyć" : "Zablokowany");
            it.setAmount(d);
            m.set(d, d == day ? glow(it) : it, c -> { if (open) missions(p, target); });
        }
        for (Mission x : plugin.missions.values()) {
            if (x.day() != day) continue;
            int slot = 19 + x.index() * 2;
            boolean done = plugin.done(id, x), open = day <= today;
            int progress = done ? x.amount() : plugin.progress(id, x);
            ItemStack it = item(open ? x.type().icon : Material.GRAY_DYE,
                    (done ? "<green><bold>" : "<gold><bold>") + x.type().title,
                    "<white>" + x.type().text(x.amount()), "",
                    "Postęp: <yellow>" + progress + "/" + x.amount(),
                    "Nagroda: <yellow>★ 1 <aqua>+" + plugin.getConfig().getInt(x.easy() ? "exp-latwa" : "exp-trudna") + " EXP",
                    done ? "<green>✔ Wykonane" : open ? "<gold>W trakcie" : "<red>Zablokowane");
            m.set(slot, done ? glow(it) : it);
            Material pane = done ? Material.LIME_STAINED_GLASS_PANE
                    : progress > 0 ? Material.YELLOW_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE;
            m.set(slot + 9, item(pane, "<white>" + (100 * progress / x.amount()) + "%"));
        }
        back(m, 49, () -> main(p));
        show(p, m);
    }

    private void chests(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(54, "<gradient:#FF9A3C:#FF3C3C><bold>Skrzynki</bold></gradient>");
        frame(m);
        m.set(20, item(Material.CHEST, "<gradient:#FF8A00:#FF2400><bold>Skrzynka Ognia</bold></gradient>",
                "Za 4 misje z jednego dnia."));
        m.set(22, item(Material.ENDER_CHEST, "<gradient:#FF2D75:#FF9D00><bold>Skrzynka Feniksa</bold></gradient>",
                "Za 14 gwiazdek.", "Masz: <yellow>" + plugin.stars(id) + "/14"));
        m.set(24, glow(item(Material.RED_SHULKER_BOX, "<gradient:#FFF27A:#7AE7FF><bold>Skrzynka Gwiazdkowa</bold></gradient>",
                "Za 28 gwiazdek.", "Masz: <yellow>" + plugin.stars(id) + "/28")));
        back(m, 49, () -> main(p));
        show(p, m);
    }

    private void pass(Player p) {
        UUID id = p.getUniqueId();
        Menu m = menu(27, "<gradient:#FF2E63:#FFC93C><bold>Karnet Premium</bold></gradient>");
        for (int i = 0; i < 27; i++) m.set(i, item(Material.BLACK_STAINED_GLASS_PANE, " "));
        for (int s : new int[]{1, 3, 5, 7}) m.set(s, item(Material.ORANGE_STAINED_GLASS_PANE, "<gold>»"));
        for (int s : new int[]{19, 21, 23, 25}) m.set(s, item(Material.ORANGE_STAINED_GLASS_PANE, "<gold>«"));
        m.set(17, item(Material.ORANGE_STAINED_GLASS_PANE, "<gold>▼"));
        for (int i = 0; i < 10; i++) {
            int level = i + 1;
            ItemStack[] rewards = plugin.passItems(level);
            boolean claimed = plugin.player(id).getBoolean("karnet." + level);
            boolean ready = plugin.premium(p) && plugin.level(id) >= level && !claimed;
            ItemStack icon = rewards.length > 0 ? rewards[0].clone() : new ItemStack(Material.CHEST_MINECART);
            ItemMeta meta = icon.getItemMeta();
            meta.displayName(line("<gradient:#FF2E63:#FFC93C><bold>Poziom " + level + "</bold></gradient>"));
            List<Component> lore = new ArrayList<>();
            for (ItemStack r : rewards) {
                lore.add(line("<gray>• " + r.getAmount() + "x ").append(Component.translatable(r.translationKey())));
            }
            if (!plugin.passCommands(level).isEmpty()) lore.add(line("<gray>• Nagroda specjalna"));
            lore.add(line(claimed ? "<green>✔ Odebrane" : !plugin.premium(p) ? "<red>Wymaga karnetu Premium"
                    : ready ? "<yellow>Kliknij, aby odebrać!" : "<red>Zdobądź więcej EXP"));
            meta.lore(lore);
            icon.setItemMeta(meta);
            m.set(PASS[i], ready ? glow(icon) : icon, c -> { plugin.claim(p, level); pass(p); });
        }
        m.set(13, item(Material.EXPERIENCE_BOTTLE, "<aqua><bold>Poziom " + plugin.level(id) + "/10",
                "EXP: <white>" + plugin.exp(id) + "/" + plugin.getConfig().getInt("exp-na-poziom") * 10));
        back(m, 9, () -> main(p));
        show(p, m);
    }

    // ---------- panel admina ----------
    void admin(Player p) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<dark_red><bold>Panel Administratora");
        frame(m);
        m.set(4, item(Material.CLOCK, "<yellow><bold>Status",
                plugin.active() ? "<green>Trwa, dzień " + plugin.day() + "/7" : "<red>Nie trwa", "Do końca: " + plugin.timeLeft()));
        m.set(20, item(Material.LIME_CONCRETE, "<green><bold>Start eventu", "SHIFT + klik", "<red>Czyści postęp graczy!"),
                c -> { if (c.isShiftClick() && !plugin.active()) { plugin.start(); admin(p); } });
        m.set(22, item(Material.RED_CONCRETE, "<red><bold>Stop eventu", "SHIFT + klik"),
                c -> { if (c.isShiftClick()) { plugin.stop(); admin(p); } });
        m.set(24, item(Material.COMPARATOR, "<aqua><bold>Przeładuj config"),
                c -> { plugin.reload(); plugin.msg(p, "<green>Przeładowano."); });
        m.set(29, item(Material.WRITABLE_BOOK, "<gold><bold>Edytor misji", "Zmieniaj ilości"), c -> editMissions(p));
        m.set(31, item(Material.GOLD_BLOCK, "<gold><bold>Edytor karnetu", "Wkładaj itemy na poziomy"), c -> editPass(p));
        m.set(33, item(Material.PLAYER_HEAD, "<gold><bold>Gracze", "Gwiazdki, EXP, Premium"), c -> players(p));
        show(p, m);
    }

    private void editMissions(Player p) {
        if (!p.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<gold><bold>Edytor misji (kolumna = dzień)");
        for (Mission x : plugin.missions.values()) {
            m.set((x.index() + 1) * 9 + x.day(), item(x.type().icon, "<gold>Dzień " + x.day() + ": " + x.type().title,
                    "<white>" + x.type().text(x.amount()), "", "Lewy: +1 | Prawy: -1", "SHIFT: po 10"), c -> {
                int step = (c.isShiftClick() ? 10 : 1) * (c.isRightClick() ? -1 : 1);
                List<String> list = new ArrayList<>(plugin.getConfig().getStringList("misje." + x.day()));
                list.set(x.index(), x.type() + ":" + Math.max(1, x.amount() + step) + ":" + (x.easy() ? "latwa" : "trudna"));
                plugin.getConfig().set("misje." + x.day(), list);
                plugin.saveConfig();
                plugin.loadMissions();
                editMissions(p);
            });
        }
        back(m, 49, () -> admin(p));
        show(p, m);
    }

    private void editPass(Player p) {
        Menu m = menu(27, "<gold><bold>Edytor karnetu (poziomy 1-10)");
        m.editor = true;
        for (int i = 0; i < 27; i++) m.set(i, item(Material.BLACK_STAINED_GLASS_PANE, " "));
        for (int i = 0; i < 10; i++) {
            m.set(PASS[i], null);
            ItemStack[] items = plugin.passItems(i + 1);
            if (items.length > 0) m.set(PASS[i], items[0].clone());
        }
        m.set(13, item(Material.PAPER, "<yellow>Jak edytować?", "Wkładaj itemy w puste sloty.", "Zamknięcie = zapis.",
                "Komendy: /gwiazdki admin karnet komenda <poziom> <komenda>"));
        show(p, m);
    }

    private void players(Player admin) {
        if (!admin.hasPermission("gwiazdki.admin")) return;
        Menu m = menu(54, "<gold><bold>Gracze online");
        int slot = 0;
        for (Player target : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            m.set(slot++, head(target, "Kliknij, aby zarządzać"), c -> manage(admin, target));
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
        Menu m = menu(27, "<gold><bold>Gracz: " + target.getName());
        m.set(4, head(target, "Gwiazdki: " + plugin.stars(id), "EXP: " + plugin.exp(id), "Premium: " + plugin.premium(target)));
        m.set(11, item(Material.NETHER_STAR, "<yellow>Gwiazdki", "Lewy: +1 | Prawy: -1"), c -> {
            plugin.addStars(target, c.isRightClick() ? -1 : 1);
            manage(admin, target);
        });
        m.set(13, item(Material.EXPERIENCE_BOTTLE, "<aqua>EXP", "Lewy: +100 | Prawy: -100"), c -> {
            plugin.player(id).set("exp", Math.max(0, plugin.exp(id) + (c.isRightClick() ? -100 : 100)));
            manage(admin, target);
        });
        m.set(15, item(Material.GOLD_INGOT, "<gold>Premium", "Kliknij, aby włączyć/wyłączyć"), c -> {
            plugin.player(id).set("premium", !plugin.player(id).getBoolean("premium"));
            manage(admin, target);
        });
        m.set(18, item(Material.TNT, "<red>Reset gracza", "SHIFT + klik"), c -> {
            if (!c.isShiftClick()) return;
            plugin.data.set("gracze." + id, null);
            manage(admin, target);
        });
        back(m, 22, () -> players(admin));
        show(admin, m);
    }

    // ---------- klikniecia ----------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        int slot = e.getRawSlot();
        if (m.editor) {
            boolean level = Arrays.stream(PASS).anyMatch(s -> s == slot);
            boolean own = slot >= m.inv.getSize() && !e.isShiftClick();
            if (e.getClick() == ClickType.DOUBLE_CLICK || (!level && !own)) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        Consumer<ClickType> action = m.clicks.get(slot);
        if (action != null) action.accept(e.getClick());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m) || !m.editor) return;
        for (int i = 0; i < 10; i++) {
            ItemStack it = m.inv.getItem(PASS[i]);
            plugin.data.set("karnet.itemy." + (i + 1), it == null ? null : new ArrayList<>(List.of(it.clone())));
        }
        plugin.save();
        plugin.msg(e.getPlayer(), "<green>Zapisano nagrody karnetu.");
    }
}
