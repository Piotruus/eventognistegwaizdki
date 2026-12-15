package pl.firestar.gwiazdki;

record Mission(int day, int index, Type type, int amount, boolean easy) {
    String key() { return day + "-" + index; }
}
