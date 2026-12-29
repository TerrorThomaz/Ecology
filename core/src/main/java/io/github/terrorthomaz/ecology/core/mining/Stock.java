package io.github.terrorthomaz.ecology.core.mining;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What a miner has dug up and not sold yet. It never sells more than this. */
public final class Stock {
    /** A miner that nobody visits does not pile up more than this many sales of one thing. */
    private static final int MOST_SALES = 12;
    private static final double ROCK_KEPT = 1 / 3.0;

    private final Map<String, Integer> items = new TreeMap<>();

    public Stock() {
        this(Map.of());
    }

    public Stock(Map<String, Integer> saved) {
        saved.forEach(this::add);
    }

    /** Ore is always worth keeping. Most plain rock breaks into rubble; the roll is between 0 and 1. */
    public static boolean isKept(boolean isOre, double roll) {
        return isOre || roll < ROCK_KEPT;
    }

    /** Things that miners do not sell are thrown away. */
    public void add(String item, int count) {
        for (Goods goods : Goods.ALL) {
            if (goods.item().equals(item) && count > 0) {
                items.put(item, Math.min(count(item) + count, MOST_SALES * goods.amount()));
            }
        }
    }

    public void sold(Goods goods) {
        items.computeIfPresent(goods.item(), (item, count) -> count > goods.amount() ? count - goods.amount() : null);
    }

    public int count(String item) {
        return items.getOrDefault(item, 0);
    }

    /** How often this can be sold now. */
    public int sales(Goods goods) {
        return count(goods.item()) / goods.amount();
    }

    public List<Goods> forSale() {
        return Goods.ALL.stream().filter(goods -> sales(goods) > 0).toList();
    }

    public Map<String, Integer> save() {
        return Map.copyOf(items);
    }
}
