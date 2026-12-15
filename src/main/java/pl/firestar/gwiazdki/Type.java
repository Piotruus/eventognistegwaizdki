package pl.firestar.gwiazdki;

import org.bukkit.Material;

public enum Type {
    ZABOJSTWA(Material.IRON_SWORD, "Wojownik", "Zabij %d graczy"),
    TOPOR(Material.IRON_AXE, "Drwal", "Zabij %d graczy toporem"),
    MIECZ(Material.DIAMOND_SWORD, "Szermierz", "Zabij %d graczy mieczem"),
    KOXY(Material.ENCHANTED_GOLDEN_APPLE, "Smakosz", "Zjedz %d koxów"),
    STRZALY(Material.BOW, "Łucznik", "Traf %d strzał w graczy"),
    CZAS(Material.CLOCK, "Wytrwały", "Spędź %d min na serwerze"),
    WALKI(Material.CROSSBOW, "Gladiator", "Stocz %d walk"),
    OBRAZENIA(Material.BLAZE_POWDER, "Niszczyciel", "Zadaj %d serc obrażeń"),
    TARCZE(Material.SHIELD, "Łamacz", "Zniszcz %d tarcz toporem"),
    TOTEMY(Material.TOTEM_OF_UNDYING, "Nieśmiertelny", "Zużyj %d totemy"),
    TRAFIENIA(Material.NETHERITE_SWORD, "Napastnik", "Traf graczy %d razy"),
    SERIA(Material.BLAZE_ROD, "Seria", "Zrób serię %d killi");

    final Material icon;
    final String title;
    private final String text;

    Type(Material icon, String title, String text) {
        this.icon = icon;
        this.title = title;
        this.text = text;
    }

    String text(int n) { return String.format(text, n); }
}
