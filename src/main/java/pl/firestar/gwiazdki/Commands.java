package pl.firestar.gwiazdki;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

final class Commands implements TabExecutor {
    private final Main plugin;

    Commands(Main plugin) { this.plugin = plugin; }

    private static int num(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            if (s instanceof Player p) plugin.gui.main(p);
            return true;
        }
        if (a[0].equalsIgnoreCase("hud") && s instanceof Player p) {
            String key = "ukryte." + p.getUniqueId();
            boolean hidden = !plugin.data.getBoolean(key);
            plugin.data.set(key, hidden);
            plugin.msg(p, hidden ? "Misje na scoreboardzie ukryte." : "Misje na scoreboardzie widoczne.");
            return true;
        }
        if (s instanceof Player pl) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "topka" -> { plugin.gui.topka(pl); return true; }
                case "osiagniecia" -> { plugin.gui.achievements(pl); return true; }
                case "statystyki" -> { plugin.gui.stats(pl); return true; }
                case "bonus" -> { plugin.claimBonus(pl); return true; }
                case "sklep" -> { plugin.gui.shop(pl); return true; }
                case "ustawienia" -> { plugin.gui.settings(pl); return true; }
                case "info" -> { plugin.gui.info(pl); return true; }
                case "zar" -> { plugin.msg(pl, "<gold>Twój Żar: <white>" + plugin.zar(pl.getUniqueId())); return true; }
                case "skrzynki" -> { plugin.gui.chests(pl); return true; }
                case "misje" -> {
                    int d = a.length > 1 ? num(a[1], 0) : plugin.day();
                    plugin.gui.missions(pl, Math.max(1, Math.min(7, d)));
                    return true;
                }
                default -> { }
            }
        }
        if (!a[0].equalsIgnoreCase("admin") || !s.hasPermission("gwiazdki.admin")) {
            plugin.msg(s, "Użyj: /gwiazdki");
            return true;
        }
        if (a.length == 1) {
            if (s instanceof Player p) plugin.gui.admin(p);
            else help(s);
            return true;
        }
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "pomoc", "help" -> help(s);
            case "status" -> plugin.msg(s, "Tryb: <white>" + plugin.modeName() + " <gray>| "
                    + (plugin.active() ? "dzień <white>" + plugin.day() + "/7 <gray>| do końca <white>" + plugin.timeLeft() : "<red>event nie trwa"));
            case "start" -> {
                if (plugin.active()) plugin.msg(s, "<red>Event już trwa.");
                else {
                    plugin.start();
                    announce();
                }
            }
            case "stop" -> { plugin.stop(); plugin.msg(s, "Event zatrzymany."); }
            case "reload" -> { plugin.reload(); plugin.msg(s, "<green>Przeładowano."); }
            case "ogloszenie" -> announce();
            case "mnoznik" -> {
                double x = a.length > 3 ? Double.parseDouble(a[2].replace(',', '.')) : 0;
                int min = a.length > 3 ? num(a[3], 0) : 0;
                if (x < 1 || min < 1) plugin.msg(s, "Użycie: mnoznik <x> <minuty>, np. mnoznik 2 60");
                else {
                    plugin.expMult = x;
                    plugin.expMultUntil = System.currentTimeMillis() + min * 60_000L;
                    Bukkit.broadcast(plugin.text(plugin.getConfig().getString("prefix") + "<yellow>EXP x" + x + " <gray>przez <white>" + min + " min<gray>!"));
                }
            }
            case "tryb" -> {
                if (a.length < 3 || !(a[2].equalsIgnoreCase("anarchia") || a[2].equalsIgnoreCase("skypvp"))) {
                    plugin.msg(s, "Użycie: tryb <anarchia|skypvp>");
                } else if (plugin.active()) {
                    plugin.msg(s, "<red>Najpierw zatrzymaj event (/gwiazdki admin stop).");
                } else {
                    plugin.setMode(a[2].toLowerCase(Locale.ROOT));
                    plugin.msg(s, "<green>Ustawiono tryb: <white>" + plugin.modeName());
                }
            }
            case "dzien" -> {
                int d = a.length > 2 ? num(a[2], 0) : 0;
                if (d < 1 || d > 7) plugin.msg(s, "Użycie: dzien <1-7>");
                else { plugin.setDay(d); plugin.msg(s, "<green>Ustawiono dzień " + d + "."); }
            }
            case "premium" -> {
                Player t = a.length > 3 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) plugin.msg(s, "<red>Użycie: premium <nick online> <true|false>");
                else {
                    plugin.player(t.getUniqueId()).set("premium", Boolean.parseBoolean(a[3]));
                    plugin.save();
                    plugin.msg(s, "Premium dla " + t.getName() + ": " + Boolean.parseBoolean(a[3]));
                }
            }
            case "gwiazdki", "exp" -> numeric(s, a);
            case "reset" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) plugin.msg(s, "<red>Użycie: reset <nick online>");
                else {
                    for (String k : new String[]{"postep", "zrobione", "gwiazdki", "exp", "odebrane", "karnet"})
                        plugin.player(t.getUniqueId()).set(k, null);
                    plugin.save();
                    plugin.msg(s, "Zresetowano postęp gracza " + t.getName());
                }
            }
            case "misja" -> {
                Player t = a.length > 4 ? Bukkit.getPlayerExact(a[2]) : null;
                Mission m = a.length > 4 ? plugin.missions.get(num(a[3], 0) + "-" + (num(a[4], 0) - 1)) : null;
                if (t == null || m == null) plugin.msg(s, "<red>Użycie: misja <nick online> <dzień 1-7> <numer 1-4>");
                else { plugin.complete(t, m); plugin.msg(s, "Zaliczono misję graczowi " + t.getName()); }
            }
            case "info" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) plugin.msg(s, "<red>Użycie: info <nick online>");
                else {
                    UUID id = t.getUniqueId();
                    plugin.msg(s, "<white>" + t.getName() + " <gray>★ <yellow>" + plugin.stars(id) + "/28 <gray>EXP <aqua>" + plugin.exp(id)
                            + " <gray>poziom <light_purple>" + plugin.level(id) + " <gray>premium <white>" + plugin.premium(t)
                            + " <gray>skrzynki <white>" + plugin.chests.count(t, "ognia") + "/" + plugin.chests.count(t, "feniksa") + "/" + plugin.chests.count(t, "gwiazdkowa"));
                }
            }
            case "skrzynka" -> chestCmd(s, a);
            case "zar" -> {
                Player t = a.length > 4 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) { plugin.msg(s, "<red>Użycie: zar <nick online> <dodaj|usun|ustaw> <ilość>"); return true; }
                int n = Math.max(0, num(a[4], 0)), cur = plugin.zar(t.getUniqueId());
                int target = switch (a[3].toLowerCase(Locale.ROOT)) { case "dodaj" -> cur + n; case "usun" -> cur - n; default -> n; };
                plugin.player(t.getUniqueId()).set("zar", Math.max(0, target));
                plugin.save();
                plugin.msg(s, "Żar gracza " + t.getName() + ": " + plugin.zar(t.getUniqueId()));
            }
            case "sklep" -> shopCmd(s, a);
            case "karnet" -> {
                int level = 0;
                if (a.length > 4 && a[2].equalsIgnoreCase("komenda") && a[3].matches("\\d{1,2}")) level = Integer.parseInt(a[3]);
                if (level < 1 || level > 10) {
                    plugin.msg(s, "Użycie: karnet komenda <1-10> <komenda z {player} | usun>");
                    return true;
                }
                String command = String.join(" ", Arrays.copyOfRange(a, 4, a.length));
                plugin.data.set("karnet.komendy." + level, command.equalsIgnoreCase("usun") ? null : List.of(command));
                plugin.save();
                plugin.msg(s, "<green>Zapisano komendę poziomu " + level);
            }
            default -> help(s);
        }
        return true;
    }

    /** sklep dodaj <cena> [limit] | skrzynka <typ> <cena> [limit] [ilosc] | usun <nr> | lista | cena <nr> <cena> | limit <nr> <n> */
    private void shopCmd(CommandSender s, String[] a) {
        String sub = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "lista";
        switch (sub) {
            case "dodaj" -> {
                if (!(s instanceof Player p) || a.length < 4) { plugin.msg(s, "<red>Użycie (w grze): sklep dodaj <cena> [limit] <gray>(przedmiot w ręce)"); return; }
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) { plugin.msg(s, "<red>Weź przedmiot do ręki."); return; }
                int n = plugin.addShop(hand.clone(), num(a[3], 1), a.length > 4 ? num(a[4], 0) : 0, null, 0);
                plugin.msg(s, "<green>Dodano pozycję #" + n + " za " + num(a[3], 1) + " Żaru.");
            }
            case "skrzynka" -> {
                if (a.length < 5 || !Main.validChest(a[3].toLowerCase(Locale.ROOT)) || a[3].equalsIgnoreCase("gwiazdkowa")) {
                    plugin.msg(s, "<red>Użycie: sklep skrzynka <ognia|feniksa> <cena> [limit] [ilość]");
                    return;
                }
                String id = a[3].toLowerCase(Locale.ROOT);
                int n = plugin.addShop(new ItemStack(Chests.icon(id)), num(a[4], 1), a.length > 5 ? num(a[5], 0) : 0, id, a.length > 6 ? num(a[6], 1) : 1);
                plugin.msg(s, "<green>Dodano skrzynkę jako pozycję #" + n);
            }
            case "usun" -> {
                int nr = a.length > 3 ? num(a[3], -1) : -1;
                if (nr < 1 || plugin.data.getConfigurationSection("sklep." + nr) == null) { plugin.msg(s, "<red>Użycie: sklep usun <numer>"); return; }
                plugin.data.set("sklep." + nr, null);
                plugin.save();
                plugin.msg(s, "<green>Usunięto pozycję #" + nr);
            }
            case "cena", "limit" -> {
                int nr = a.length > 4 ? num(a[3], -1) : -1;
                if (nr < 1 || plugin.data.getConfigurationSection("sklep." + nr) == null) { plugin.msg(s, "<red>Użycie: sklep " + sub + " <numer> <wartość>"); return; }
                plugin.data.set("sklep." + nr + "." + (sub.equals("cena") ? "cena" : "limit"), Math.max(sub.equals("cena") ? 1 : 0, num(a[4], 0)));
                plugin.save();
                plugin.msg(s, "<green>Zapisano.");
            }
            default -> {
                for (int nr : plugin.shopNrs()) {
                    var sec = plugin.data.getConfigurationSection("sklep." + nr);
                    if (sec == null) continue;
                    ItemStack it = sec.getItemStack("przedmiot");
                    String what = sec.getString("skrzynka") != null ? "skrzynka " + sec.getString("skrzynka") + " x" + sec.getInt("ilosc", 1)
                            : it == null ? "?" : it.getAmount() + "x " + it.getType().name();
                    plugin.msg(s, "<gold>#" + nr + " <white>" + what + " <gray>cena <gold>" + sec.getInt("cena") + " <gray>limit <white>" + sec.getInt("limit"));
                }
            }
        }
    }

    private void announce() {
        Bukkit.broadcast(plugin.text(plugin.getConfig().getString("prefix") + "<yellow>Event wystartował! <gray>Tryb: <white>"
                + plugin.modeName() + " <gray>• wpisz <white>/gwiazdki"));
        for (Player p : Bukkit.getOnlinePlayers()) p.playSound(p.getLocation(), "entity.firework_rocket.launch", 1f, 1f);
    }

    /** gwiazdki|exp <nick> <dodaj|usun|ustaw> <n> */
    private void numeric(CommandSender s, String[] a) {
        Player t = a.length > 4 ? Bukkit.getPlayerExact(a[2]) : null;
        if (t == null) { plugin.msg(s, "<red>Użycie: " + a[1] + " <nick online> <dodaj|usun|ustaw> <ilość>"); return; }
        UUID id = t.getUniqueId();
        boolean stars = a[1].equalsIgnoreCase("gwiazdki");
        int n = Math.max(0, num(a[4], 0)), cur = stars ? plugin.stars(id) : plugin.exp(id);
        int target = switch (a[3].toLowerCase(Locale.ROOT)) {
            case "dodaj" -> cur + n;
            case "usun" -> cur - n;
            default -> n;
        };
        if (stars) plugin.addStars(t, Math.max(0, Math.min(Main.TOTAL, target)) - cur);
        else plugin.player(id).set("exp", Math.max(0, target));
        plugin.save();
        plugin.msg(s, "Ustawiono " + a[1] + " gracza " + t.getName() + " na " + (stars ? plugin.stars(id) : plugin.exp(id)));
    }

    private void chestCmd(CommandSender s, String[] a) {
        String sub = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "give" -> {
                if (a.length < 5 || !Main.validChest(a[4].toLowerCase(Locale.ROOT))) {
                    plugin.msg(s, "Użycie: skrzynka give <nick> <ognia|feniksa|gwiazdkowa> [ilość]");
                    return;
                }
                String type = a[4].toLowerCase(Locale.ROOT);
                int n = Math.max(1, a.length > 5 ? num(a[5], 1) : 1);
                plugin.chests.give(plugin.offline(a[3]), type, n);
                plugin.msg(s, "Dano " + n + "x " + Main.chestName(type) + " <gray>graczowi " + a[3]);
            }
            case "take" -> {
                Player t = a.length > 4 ? Bukkit.getPlayerExact(a[3]) : null;
                if (t == null || !Main.validChest(a[4].toLowerCase(Locale.ROOT))) {
                    plugin.msg(s, "Użycie: skrzynka take <nick online> <typ> [ilość]");
                    return;
                }
                int took = plugin.chests.take(t, a[4].toLowerCase(Locale.ROOT), Math.max(1, a.length > 5 ? num(a[5], 1) : 1));
                plugin.msg(s, "Zabrano " + took + " skrzynek.");
            }
            case "all" -> {
                if (a.length < 4 || !Main.validChest(a[3].toLowerCase(Locale.ROOT))) {
                    plugin.msg(s, "Użycie: skrzynka all <typ> [ilość]");
                    return;
                }
                String type = a[3].toLowerCase(Locale.ROOT);
                int n = Math.max(1, a.length > 4 ? num(a[4], 1) : 1);
                for (Player p : Bukkit.getOnlinePlayers()) {
                    plugin.chests.give(p, type, n);
                    plugin.msg(p, "Prezent dla wszystkich: " + Main.chestName(type) + " <gray>x" + n);
                }
            }
            case "open" -> {
                Player t = a.length > 4 ? Bukkit.getPlayerExact(a[3]) : null;
                if (t == null || !Main.validChest(a[4].toLowerCase(Locale.ROOT))) plugin.msg(s, "Użycie: skrzynka open <nick online> <typ>");
                else plugin.chests.open(t, a[4].toLowerCase(Locale.ROOT), false);
            }
            case "klucze" -> {
                Player t = a.length > 3 ? Bukkit.getPlayerExact(a[3]) : null;
                if (t == null) plugin.msg(s, "Użycie: skrzynka klucze <nick online>");
                else plugin.msg(s, a[3] + " ma w ekwipunku: ognia <white>" + plugin.chests.count(t, "ognia") + "<gray>, feniksa <white>"
                        + plugin.chests.count(t, "feniksa") + "<gray>, gwiazdkowa <white>" + plugin.chests.count(t, "gwiazdkowa"));
            }
            case "postaw" -> {
                if (!(s instanceof Player p) || a.length < 4 || !Main.validChest(a[3].toLowerCase(Locale.ROOT))) {
                    plugin.msg(s, "Użycie (w grze): skrzynka postaw <ognia|feniksa|gwiazdkowa> [kąt 0-359]");
                    return;
                }
                Float angle = null;
                if (a.length >= 5) {
                    try { angle = Float.parseFloat(a[4]); }
                    catch (NumberFormatException ex) { plugin.msg(s, "<red>Kąt musi być liczbą 0-359."); return; }
                }
                plugin.chests.place(p, a[3].toLowerCase(Locale.ROOT), angle);
                plugin.msg(s, "<green>Postawiono wystawę. Usuniesz ją: /gwiazdki admin skrzynka usun <gray>(stojąc obok).");
            }
            case "usun" -> {
                if (!(s instanceof Player p)) return;
                plugin.msg(s, "Usunięto elementów: " + plugin.chests.removeNearby(p));
            }
            case "edytuj", "podglad" -> {
                if (!(s instanceof Player p) || a.length < 4 || !Main.validChest(a[3].toLowerCase(Locale.ROOT))) {
                    plugin.msg(s, "Użycie (w grze): skrzynka " + sub + " <ognia|feniksa|gwiazdkowa>");
                    return;
                }
                if (sub.equals("edytuj")) plugin.gui.editLoot(p, a[3].toLowerCase(Locale.ROOT));
                else plugin.gui.preview(p, a[3].toLowerCase(Locale.ROOT), null);
            }
            case "waga" -> {
                if (!(s instanceof Player p) || a.length < 4) { plugin.msg(s, "Użycie (w grze): skrzynka waga <liczba> (przedmiot w ręce)"); return; }
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) { plugin.msg(s, "<red>Weź przedmiot do ręki."); return; }
                plugin.chests.setWeight(hand, num(a[3], 10));
                plugin.msg(s, "<green>Waga przedmiotu: " + plugin.chests.weight(hand) + " <gray>(mniejsza = rzadszy)");
            }
            default -> plugin.msg(s, "skrzynka give|take|all|open|klucze|postaw|usun|edytuj|podglad|waga");
        }
    }

    private void help(CommandSender s) {
        for (String l : new String[]{
                "<gold>/gwiazdki admin <gray>- panel w grze",
                "<gold>status | start | stop | reload | ogloszenie",
                "<gold>tryb <anarchia|skypvp> | dzien <1-7>",
                "<gold>premium <nick> <true|false>",
                "<gold>gwiazdki|exp <nick> <dodaj|usun|ustaw> <n>",
                "<gold>misja <nick> <dzień> <nr> | reset <nick> | info <nick>",
                "<gold>mnoznik <x> <minuty> | skrzynka give|take <nick> <typ> [n] | all <typ> [n] | open <nick> <typ>",
                "<gold>skrzynka klucze <nick> | postaw <typ> | usun | edytuj <typ> | podglad <typ> | waga <n>",
                "<gold>karnet komenda <1-10> <komenda|usun>",
                "<gold>zar <nick> <dodaj|usun|ustaw> <n>",
                "<gold>sklep lista | dodaj <cena> [limit] | skrzynka <typ> <cena> [limit] [ilość]",
                "<gold>sklep usun <nr> | cena <nr> <cena> | limit <nr> <n>"}) plugin.msg(s, l);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        boolean admin = s.hasPermission("gwiazdki.admin");
        List<String> types = List.of("ognia", "feniksa", "gwiazdkowa");
        if (a.length == 1) return admin ? List.of("hud", "misje", "topka", "osiagniecia", "statystyki", "bonus", "skrzynki", "sklep", "ustawienia", "info", "zar", "admin")
                : List.of("hud", "misje", "topka", "osiagniecia", "statystyki", "bonus", "skrzynki", "sklep", "ustawienia", "info", "zar");
        if (!admin || !a[0].equalsIgnoreCase("admin")) return List.of();
        if (a.length == 2) return List.of("pomoc", "status", "start", "stop", "reload", "ogloszenie", "mnoznik", "tryb", "dzien", "premium",
                "gwiazdki", "exp", "misja", "reset", "info", "skrzynka", "karnet", "zar", "sklep");
        String sub = a[1].toLowerCase(Locale.ROOT);
        if (a.length == 3) {
            switch (sub) {
                case "tryb": return List.of("anarchia", "skypvp");
                case "skrzynka": return List.of("give", "take", "all", "open", "klucze", "postaw", "usun", "edytuj", "podglad", "waga");
                case "karnet": return List.of("komenda");
                case "sklep": return List.of("lista", "dodaj", "skrzynka", "usun", "cena", "limit");
                case "zar": return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
                case "premium": case "gwiazdki": case "exp": case "misja": case "reset": case "info":
                    return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
                default: return List.of();
            }
        }
        if (a.length == 4) {
            if (sub.equals("gwiazdki") || sub.equals("exp") || sub.equals("zar")) return List.of("dodaj", "usun", "ustaw");
            if (sub.equals("sklep") && a[2].equalsIgnoreCase("skrzynka")) return List.of("ognia", "feniksa");
            if (sub.equals("premium")) return List.of("true", "false");
            if (sub.equals("skrzynka")) {
                String c = a[2].toLowerCase(Locale.ROOT);
                if (c.equals("all") || c.equals("edytuj") || c.equals("podglad") || c.equals("postaw")) return types;
                if (c.equals("give") || c.equals("take") || c.equals("open") || c.equals("klucze"))
                    return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
            }
        }
        if (a.length == 5 && sub.equals("skrzynka")) return types;
        return List.of();
    }
}
