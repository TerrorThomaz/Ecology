package io.github.terrorthomaz.ecology.core.mining;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What a miner has dug up and not sold yet. It never sells more than this. */
public final class Stock {
    private final Map<String, Integer> items = new TreeMap<>();

    public Stock() {
        this(Map.of());
    }

    public Stock(Map<String, Integer> saved) {
        saved.forEach(this::add);
    }

    /**
     * Whether the miner takes what is at this place. The answer for a place stays the same, so ore that it leaves in a
     * wall stays there for a player.
     */
    public boolean wants(String item, int x, int y, int z) {
        Goods goods = Goods.of(item);
        return goods != null && count(item) < goods.most() && Chance.at(x, y, z) < goods.kept();
    }

    /** Things that miners do not sell are thrown away, and so is what goes over the most they carry. */
    public void add(String item, int count) {
        Goods goods = Goods.of(item);
        if (goods != null && count > 0) {
            items.put(item, Math.min(count(item) + count, goods.most()));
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
