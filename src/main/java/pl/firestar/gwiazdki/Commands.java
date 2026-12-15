package pl.firestar.gwiazdki;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.*;

final class Commands implements TabExecutor {
    private final Main plugin;

    Commands(Main plugin) { this.plugin = plugin; }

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
        if (!a[0].equalsIgnoreCase("admin") || !s.hasPermission("gwiazdki.admin")) {
            plugin.msg(s, "Użyj: /gwiazdki");
            return true;
        }
        if (a.length == 1) {
            if (s instanceof Player p) plugin.gui.admin(p);
            else plugin.msg(s, "/gwiazdki admin start|stop|reload|premium <nick> <true|false>");
            return true;
        }
        switch (a[1].toLowerCase(Locale.ROOT)) {
            case "start" -> {
                if (plugin.active()) plugin.msg(s, "<red>Event już trwa.");
                else {
                    plugin.start();
                    Bukkit.broadcast(plugin.text(plugin.getConfig().getString("prefix") + "<yellow>Event wystartował! Wpisz /gwiazdki"));
                }
            }
            case "stop" -> { plugin.stop(); plugin.msg(s, "Event zatrzymany."); }
            case "reload" -> { plugin.reload(); plugin.msg(s, "<green>Przeładowano."); }
            case "premium" -> {
                Player t = a.length > 3 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) plugin.msg(s, "<red>Gracz musi być online. Użycie: premium <nick> <true|false>");
                else {
                    plugin.player(t.getUniqueId()).set("premium", Boolean.parseBoolean(a[3]));
                    plugin.save();
                    plugin.msg(s, "Ustawiono premium dla " + t.getName());
                }
            }
            case "karnet" -> {
                // /gwiazdki admin karnet komenda <poziom> <komenda...|usun>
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
            default -> plugin.msg(s, "<red>Nieznana opcja.");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        boolean admin = s.hasPermission("gwiazdki.admin");
        if (a.length == 1) return admin ? List.of("hud", "admin") : List.of("hud");
        if (a.length == 2 && admin && a[0].equalsIgnoreCase("admin")) return List.of("start", "stop", "reload", "premium", "karnet");
        return null;
    }
}
