package io.github.terrorthomaz.ecology.core.selling;

import java.util.Comparator;
import java.util.List;

/**
 * What a customer who isn't there gets for the payment in the chest.
 *
 * @param sale which of the sales, counted from 0
 * @param times how often
 */
public record Purchase(int sale, int times) {
    /**
     * Honey first when there are bottles, because nobody puts those there for something else. Then the most special
     * thing that the emeralds are enough for.
     *
     * @param mostItems how many items can be carried at once; one sale is always possible
     * @return null when nothing can be bought
     */
    public static Purchase choose(List<Sale> sales, int emeralds, int bottles, int mostItems) {
        Comparator<Purchase> best = Comparator.<Purchase, Boolean>comparing(purchase -> sales.get(purchase.sale).needsBottle())
                .thenComparing(purchase -> sales.get(purchase.sale).worth());
        Purchase chosen = null;
        for (int i = 0; i < sales.size(); i++) {
            Purchase purchase = new Purchase(i, times(sales.get(i), emeralds, bottles, mostItems));
            if (purchase.times > 0 && (chosen == null || best.compare(purchase, chosen) > 0)) {
                chosen = purchase;
            }
        }
        return chosen;
    }

    private static int times(Sale sale, int emeralds, int bottles, int mostItems) {
        int times = Math.min(sale.left(), emeralds / sale.emeralds());
        times = Math.min(times, Math.max(1, mostItems / sale.amount()));
        return sale.needsBottle() ? Math.min(times, bottles) : times;
    }
}
