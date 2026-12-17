# Ogniste Gwiazdki (Paper 1.21+, Java 21)

Tryby: **anarchia** i **skypvp** (config: `tryb`, albo `/gwiazdki admin tryb <nazwa>`).

## Budowanie na GitHubie
1. Wrzuć wszystkie pliki (z folderem .github) do repozytorium.
2. Zakładka **Actions** -> **Build** -> poczekaj na zielony ptaszek.
3. Pobierz artefakt **OgnisteGwiazdki** (zip z .jar), wrzuć .jar do `plugins/`.

## Paczka zasobów
Jest wbudowana w plugin. W config.yml: `texturepack.wlacz: true`, `adres` (IP lub domena), otwórz port `8123` TCP. Bez tego GUI działa w zwykłym stylu.

## Skrzynki
Gracze dostają skrzynki jako przedmioty (PPM = otwarcie z animacją). Wystawa w świecie: `/gwiazdki admin skrzynka postaw <typ>` (usuń: stań obok i `skrzynka usun`).

## Pierwszy start
1. `/gwiazdki admin skrzynka edytuj ognia` (i feniksa, gwiazdkowa) - włóż nagrody, zamknij GUI.
2. Szansa: weź przedmiot do ręki, `/gwiazdki admin skrzynka waga <n>` (domyślnie 10, mniej = rzadziej), potem włóż do edytora.
3. `/gwiazdki admin` -> Shift + klik Start.

## Komendy admina
`/gwiazdki admin pomoc` pokazuje całą listę.
