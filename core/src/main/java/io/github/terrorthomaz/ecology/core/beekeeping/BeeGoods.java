package io.github.terrorthomaz.ecology.core.beekeeping;

/** What bees make and a beekeeper sells, for one emerald at a time. */
public enum BeeGoods {
    HONEYCOMB("minecraft:honeycomb", 3, 3, 8, false),
    HONEY("minecraft:honey_bottle", 1, 1, 8, true);

    private final String item;
    /** What one full hive gives, the same as a player gets from it. */
    private final int perHive;
    /** How many go into one sale. */
    private final int amount;
    /** The beekeeper stops collecting when it has this many sales in stock. */
    private final int mostSales;
    /** Whether the customer has to bring an empty bottle. */
    private final boolean needsBottle;

    BeeGoods(String item, int perHive, int amount, int mostSales, boolean needsBottle) {
        this.item = item;
        this.perHive = perHive;
        this.amount = amount;
        this.mostSales = mostSales;
        this.needsBottle = needsBottle;
    }

    public String item() {
        return item;
    }

    public int perHive() {
        return perHive;
    }

    public int amount() {
        return amount;
    }

    public boolean needsBottle() {
        return needsBottle;
    }

    int most() {
        return amount * mostSales;
    }
}
