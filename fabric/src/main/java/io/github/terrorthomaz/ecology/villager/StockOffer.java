package io.github.terrorthomaz.ecology.villager;

import io.github.terrorthomaz.ecology.core.selling.Sale;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;

/** Sells what a villager really has. Unlike other trades it does not fill up again by itself. */
public final class StockOffer extends MerchantOffer {
    /** How much a good or bad name with villagers changes the price, as for their other cheap goods. */
    private static final float PRICE_MULTIPLIER = 0.05F;

    private final Runnable whenSold;

    /**
     * @param alsoPaid something that the customer hands over besides the emeralds
     * @param whenSold takes one sale out of the stock
     */
    public StockOffer(int emeralds, Optional<ItemCost> alsoPaid, String item, int amount, int sales, int experience, Runnable whenSold) {
        super(new ItemCost(Items.EMERALD, emeralds), alsoPaid,
                new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)), amount),
                sales, experience, PRICE_MULTIPLIER);
        this.whenSold = whenSold;
    }

    Sale sale() {
        return new Sale(getResult().getCount(), getBaseCostA().getCount(), getItemCostB().isPresent(), getMaxUses() - getUses(), getXp());
    }

    @Override
    public void increaseUses() {
        super.increaseUses();
        whenSold.run();
    }

    @Override
    public void resetUses() {
        // Only work brings in more.
    }

    @Override
    public boolean needsRestock() {
        return false;
    }

    @Override
    public void updateDemand() {
        // What the land gives does not depend on what people buy.
    }
}
