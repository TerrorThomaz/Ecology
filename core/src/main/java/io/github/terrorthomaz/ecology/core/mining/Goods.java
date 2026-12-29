package io.github.terrorthomaz.ecology.core.mining;

import java.util.List;

/**
 * What a miner sells: so many of an item, for so many emeralds. Coal, iron, gold and diamonds cost more than other
 * villagers pay for them, so that nobody gets rich by carrying them from one to the other.
 *
 * @param kept what part of it the miner takes along
 * @param mostSales the miner stops collecting it when it has this many sales in stock
 */
public record Goods(String item, int amount, int emeralds, int experience, double kept, int mostSales) {
    private static final double ROCK = 1 / 6.0;
    /** What the ground gives of gold and diamonds, the rarest. */
    private static final int RAREST = 24;

    static final List<Goods> ALL = List.of(
            new Goods("minecraft:cobblestone", 16, 1, 1, ROCK, 2),
            new Goods("minecraft:cobbled_deepslate", 16, 1, 1, ROCK, 2),
            new Goods("minecraft:granite", 12, 1, 1, ROCK, 2),
            new Goods("minecraft:diorite", 12, 1, 1, ROCK, 2),
            new Goods("minecraft:andesite", 12, 1, 1, ROCK, 2),
            new Goods("minecraft:tuff", 16, 1, 1, ROCK, 2),
            new Goods("minecraft:raw_copper", 8, 1, 2, whenFound(287), 3),
            new Goods("minecraft:coal", 8, 1, 2, whenFound(74), 3),
            new Goods("minecraft:raw_iron", 3, 1, 3, whenFound(76), 4),
            new Goods("minecraft:redstone", 6, 1, 3, whenFound(162), 4),
            new Goods("minecraft:lapis_lazuli", 4, 1, 3, whenFound(150), 5),
            new Goods("minecraft:raw_gold", 2, 1, 5, whenFound(25), 8),
            new Goods("minecraft:diamond", 1, 8, 15, whenFound(24), 8));

    static Goods of(String item) {
        return ALL.stream().filter(goods -> goods.item.equals(item)).findFirst().orElse(null);
    }

    int most() {
        return amount * mostSales;
    }

    /**
     * The more of something there is, the less of it a miner takes. The numbers are items per chunk, counted in 200
     * chunks of two natural worlds and multiplied by what one block of ore drops. The root keeps copper, which is
     * twelve times as common as diamond, from disappearing altogether.
     */
    private static double whenFound(int perChunk) {
        return Math.min(1, Math.sqrt((double) RAREST / perChunk));
    }
}
