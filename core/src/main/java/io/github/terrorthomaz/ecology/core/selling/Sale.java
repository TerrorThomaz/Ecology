package io.github.terrorthomaz.ecology.core.selling;

/**
 * Something that a villager has for sale.
 *
 * @param amount how many the customer gets each time
 * @param needsBottle whether the customer also has to hand over an empty bottle
 * @param left how often it can still be sold
 * @param worth how special it is; a miner finds a diamond less often than a cobblestone
 */
public record Sale(int amount, int emeralds, boolean needsBottle, int left, int worth) {
}
