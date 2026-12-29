package io.github.terrorthomaz.ecology.core.mining;

import java.util.List;

/**
 * What a miner sells: so many of an item, for so many emeralds. Coal, iron, gold and diamonds cost more than other
 * villagers pay for them, so that nobody gets rich by carrying them from one to the other.
 */
public record Goods(String item, int amount, int emeralds, int experience) {
    static final List<Goods> ALL = List.of(
            new Goods("minecraft:cobblestone", 16, 1, 1),
            new Goods("minecraft:cobbled_deepslate", 16, 1, 1),
            new Goods("minecraft:granite", 12, 1, 1),
            new Goods("minecraft:diorite", 12, 1, 1),
            new Goods("minecraft:andesite", 12, 1, 1),
            new Goods("minecraft:tuff", 16, 1, 1),
            new Goods("minecraft:coal", 8, 1, 2),
            new Goods("minecraft:raw_copper", 8, 1, 2),
            new Goods("minecraft:raw_iron", 3, 1, 3),
            new Goods("minecraft:raw_gold", 2, 1, 5),
            new Goods("minecraft:redstone", 6, 1, 3),
            new Goods("minecraft:lapis_lazuli", 4, 1, 3),
            new Goods("minecraft:diamond", 1, 8, 15));
}
