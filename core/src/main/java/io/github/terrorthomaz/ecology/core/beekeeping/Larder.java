package io.github.terrorthomaz.ecology.core.beekeeping;

import java.util.EnumMap;
import java.util.Map;

/** What a beekeeper has harvested and not sold yet. It never sells more than this. */
public final class Larder {
    private final Map<BeeGoods, Integer> goods = new EnumMap<>(BeeGoods.class);

    public Larder() {
        this(0, 0);
    }

    public Larder(int honeycombs, int honey) {
        add(BeeGoods.HONEYCOMB, honeycombs);
        add(BeeGoods.HONEY, honey);
    }

    /** What to take from the next full hive: what there is least of, or null when there is enough of everything. */
    public BeeGoods wanted() {
        BeeGoods least = null;
        for (BeeGoods kind : BeeGoods.values()) {
            if (count(kind) < kind.most() && (least == null || sales(kind) < sales(least))) {
                least = kind;
            }
        }
        return least;
    }

    public void harvest(BeeGoods kind) {
        add(kind, kind.perHive());
    }

    private void add(BeeGoods kind, int count) {
        goods.put(kind, Math.clamp((long) count(kind) + count, 0, kind.most()));
    }

    public void sold(BeeGoods kind) {
        add(kind, -kind.amount());
    }

    public int count(BeeGoods kind) {
        return goods.getOrDefault(kind, 0);
    }

    /** How often this can be sold now. */
    public int sales(BeeGoods kind) {
        return count(kind) / kind.amount();
    }
}
