package pl.firestar.gwiazdki;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;

import java.util.*;

final class Hud {
    private final Main plugin;
    private final Map<UUID, Scoreboard> boards = new HashMap<>();

    Hud(Main plugin) { this.plugin = plugin; }

    void update(Player p) {
        UUID id = p.getUniqueId();
        boolean show = plugin.getConfig().getBoolean("scoreboard", true) && plugin.active()
                && !plugin.data.getBoolean("ukryte." + id);
        if (!show) {
            Scoreboard old = boards.remove(id);
            if (old != null && p.getScoreboard() == old) p.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            return;
        }
        List<String> lines = new ArrayList<>();
        int day = plugin.day();
        lines.add("<gray>Nick: <yellow>" + p.getName());
        lines.add("<gray>Dzień <white>" + day + "/7 <gray>| <yellow>★ " + plugin.stars(id) + "/28");
        lines.add(" ");
        boolean all = true;
        for (Mission m : plugin.missions.values()) {
            if (m.day() != day) continue;
            boolean done = plugin.done(id, m);
            all &= done;
            lines.add("<gold>#" + (m.index() + 1) + " " + m.type().title + " "
                    + (done ? "<green>✔" : "<white>" + plugin.progress(id, m) + "/" + m.amount()));
            lines.add("<dark_gray> └ <gray>" + m.type().text(m.amount()));
        }
        if (all) lines.add("<green>Wszystko zrobione!");
        lines.add("  ");
        lines.add("<gold>" + plugin.getConfig().getString("scoreboard-adres", ""));

        Scoreboard board = boards.computeIfAbsent(id, k -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective o = board.getObjective("gwiazdki");
        if (o == null) {
            o = board.registerNewObjective("gwiazdki", Criteria.DUMMY,
                    plugin.text("<gradient:#FF3D00:#FFD600><bold>OGNISTE GWIAZDKI</bold></gradient>"));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
        }
        for (int i = 0; i < 15; i++) {
            String entry = "linia" + i;
            if (i < lines.size()) {
                Score s = o.getScore(entry);
                s.setScore(15 - i);
                s.customName(plugin.text(lines.get(i)));
            } else {
                board.resetScores(entry);
            }
        }
        if (p.getScoreboard() != board) p.setScoreboard(board);
    }
}
